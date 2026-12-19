import { LatentError } from "./latent/errors";
import {
  FujiPtpClient,
  OP_GET_DEVICE_INFO,
  OP_GET_DEVICE_PROP_VALUE,
  OP_SET_DEVICE_PROP_VALUE,
  RESP_OK,
  type PtpResponse,
} from "./latent/ptp-client";

const BRIDGE_URL = "http://127.0.0.1:47123";

export interface IPtpClient {
  openSession(): Promise<void>;
  closeSession(): Promise<void>;
  command(opcode: number, params?: number[], dataPayload?: Uint8Array): Promise<PtpResponse>;
  getPropU16(propCode: number): Promise<number | null>;
  getPropRaw(propCode: number): Promise<Uint8Array | null>;
  setPropU16(propCode: number, value: number): Promise<number>;
}

export async function isBridgeRunning(): Promise<boolean> {
  try {
    const ctrl = new AbortController();
    const t = setTimeout(() => ctrl.abort(), 500);
    const res = await fetch(`${BRIDGE_URL}/ping`, { signal: ctrl.signal });
    clearTimeout(t);
    if (!res.ok) return false;
    const data = await res.json();
    return Boolean(data?.ok);
  } catch {
    return false;
  }
}

export class BridgePtpClient implements IPtpClient {
  model = "Fujifilm Camera";

  async openSession(): Promise<void> {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 15000);
    try {
      const res = await fetch(`${BRIDGE_URL}/connect`, { signal: ctrl.signal });
      const data = await res.json();
      if (!res.ok || !data?.ok) {
        throw new LatentError("UsbDisconnect", data?.error || "Bridge connection failed");
      }
      if (data.model) this.model = String(data.model);
    } finally {
      clearTimeout(timer);
    }
  }

  async closeSession(): Promise<void> {
    try {
      await fetch(`${BRIDGE_URL}/disconnect`);
    } catch {
      // ignore
    }
  }

  async command(opcode: number, params: number[] = [], dataPayload?: Uint8Array): Promise<PtpResponse> {
    let dataBase64 = "";
    if (dataPayload && dataPayload.byteLength > 0) {
      let bin = "";
      for (let i = 0; i < dataPayload.byteLength; i++) bin += String.fromCharCode(dataPayload[i]);
      dataBase64 = btoa(bin);
    }
    const expectRead = opcode === OP_GET_DEVICE_INFO || opcode === OP_GET_DEVICE_PROP_VALUE;
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 15000);
    try {
      const res = await fetch(`${BRIDGE_URL}/command`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ opcode, params, dataBase64, expectRead }),
        signal: ctrl.signal,
      });
      const out = await res.json();
      if (!res.ok) {
        throw new LatentError("PtpStall", out?.error || "Bridge command failed");
      }
      let bytes = new Uint8Array(0);
      if (out.dataBase64) {
        const bin = atob(out.dataBase64);
        bytes = new Uint8Array(bin.length);
        for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
      }
      return {
        code: Number(out.code ?? RESP_OK),
        params: Array.isArray(out.params) ? out.params : [],
        data: bytes,
      };
    } finally {
      clearTimeout(timer);
    }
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

export type { FujiPtpClient };
