import { LatentError } from "./errors";
import type { PtpTransport } from "./transport";

export const CONTAINER_COMMAND = 0x0001;
export const CONTAINER_DATA = 0x0002;
export const CONTAINER_RESPONSE = 0x0003;
export const CONTAINER_EVENT = 0x0004;

export const OP_GET_DEVICE_INFO = 0x1001;
export const OP_OPEN_SESSION = 0x1002;
export const OP_CLOSE_SESSION = 0x1003;
export const OP_GET_DEVICE_PROP_VALUE = 0x1015;
export const OP_SET_DEVICE_PROP_VALUE = 0x1016;

export const RESP_OK = 0x2001;
export const RESP_SESSION_ALREADY_OPEN = 0x201e;
export const RESP_DEVICE_BUSY = 0x2019;
export const RESP_OPERATION_NOT_SUPPORTED = 0x2005;
export const RESP_DEVICE_PROP_NOT_SUPPORTED = 0x200a;
export const RESP_INVALID_DEVICE_PROP_VALUE = 0x201c;

export interface PtpResponse {
  code: number;
  params: number[];
  data: Uint8Array;
}

function buildContainer(
  type: number,
  code: number,
  transactionId: number,
  params: number[] = [],
  payload?: Uint8Array
): Uint8Array {
  const payloadLen = payload ? payload.byteLength : 0;
  const totalLen = 12 + params.length * 4 + payloadLen;
  const buf = new ArrayBuffer(totalLen);
  const view = new DataView(buf);
  view.setUint32(0, totalLen, true);
  view.setUint16(4, type, true);
  view.setUint16(6, code, true);
  view.setUint32(8, transactionId, true);
  for (let i = 0; i < params.length; i++) {
    view.setUint32(12 + i * 4, params[i] >>> 0, true);
  }
  if (payload && payloadLen > 0) {
    new Uint8Array(buf, 12 + params.length * 4).set(payload);
  }
  return new Uint8Array(buf);
}

function concatBytes(chunks: Uint8Array[]): Uint8Array {
  const total = chunks.reduce((acc, c) => acc + c.byteLength, 0);
  const out = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) {
    out.set(c, offset);
    offset += c.byteLength;
  }
  return out;
}

export class FujiPtpClient {
  private txId = 0;
  private sessionOpened = false;

  constructor(private readonly transport: PtpTransport) {}

  async openSession(): Promise<void> {
    if (this.sessionOpened) return;
    const res = await this.command(OP_OPEN_SESSION, [1]);
    if (res.code !== RESP_OK && res.code !== RESP_SESSION_ALREADY_OPEN) {
      throw new LatentError("PtpStall", `OpenSession failed: 0x${res.code.toString(16)}`);
    }
    this.sessionOpened = true;
  }

  async closeSession(): Promise<void> {
    try {
      if (this.sessionOpened) {
        await this.command(OP_CLOSE_SESSION);
      }
    } catch {
      // best effort
    } finally {
      this.sessionOpened = false;
      await this.transport.close();
    }
  }

  async command(opcode: number, params: number[] = [], dataPayload?: Uint8Array): Promise<PtpResponse> {
    for (let attempt = 0; attempt < 2; attempt++) {
      const tid = ++this.txId;
      const cmd = buildContainer(CONTAINER_COMMAND, opcode, tid, params);
      await this.transport.send(cmd);

      if (dataPayload) {
        const dataFrame = buildContainer(CONTAINER_DATA, opcode, tid, [], dataPayload);
        await this.transport.send(dataFrame);
      }

      let data = new Uint8Array(0);
      while (true) {
        const raw = await this.readFullContainer();
        const view = new DataView(raw.buffer, raw.byteOffset, raw.byteLength);
        const type = view.getUint16(4, true);
        const code = view.getUint16(6, true);

        if (type === CONTAINER_EVENT) {
          continue;
        }
        if (type === CONTAINER_DATA) {
          data = raw.slice(12);
          continue;
        }
        if (type === CONTAINER_RESPONSE) {
          const respParams: number[] = [];
          for (let off = 12; off + 4 <= raw.byteLength; off += 4) {
            respParams.push(view.getUint32(off, true));
          }
          if (code === RESP_DEVICE_BUSY && attempt === 0) {
            await new Promise((r) => setTimeout(r, 150));
            break;
          }
          return { code, params: respParams, data };
        }
        throw new LatentError("PtpStall", `Unexpected PTP container type: 0x${type.toString(16)}`);
      }
    }
    throw new LatentError("PtpStall", "Camera busy (0x2019)");
  }

  private async readFullContainer(): Promise<Uint8Array> {
    const first = await this.transport.receive();
    if (first.byteLength < 12) {
      throw new LatentError("PtpStall", "Truncated PTP header");
    }
    const view = new DataView(first.buffer, first.byteOffset, first.byteLength);
    const totalLen = view.getUint32(0, true);
    if (totalLen < 12) {
      throw new LatentError("PtpStall", "Invalid PTP container length");
    }
    if (first.byteLength >= totalLen) {
      return first.slice(0, totalLen);
    }
    const chunks = [first];
    let collected = first.byteLength;
    while (collected < totalLen) {
      const next = await this.transport.receive();
      if (next.byteLength === 0) break;
      chunks.push(next);
      collected += next.byteLength;
    }
    return concatBytes(chunks).slice(0, totalLen);
  }

  async getPropU16(propCode: number): Promise<number | null> {
    const res = await this.command(OP_GET_DEVICE_PROP_VALUE, [propCode]);
    if (res.code !== RESP_OK || res.data.byteLength < 2) return null;
    const view = new DataView(res.data.buffer, res.data.byteOffset, res.data.byteLength);
    return view.getUint16(0, true);
  }

  async getPropRaw(propCode: number): Promise<Uint8Array | null> {
    const res = await this.command(OP_GET_DEVICE_PROP_VALUE, [propCode]);
    if (res.code !== RESP_OK) return null;
    return res.data;
  }

  async setPropU16(propCode: number, value: number): Promise<number> {
    const payload = new Uint8Array(2);
    new DataView(payload.buffer).setUint16(0, value & 0xffff, true);
    const res = await this.command(OP_SET_DEVICE_PROP_VALUE, [propCode], payload);
    return res.code;
  }
}
