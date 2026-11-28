import {
  COLOR_CHROME_OPTIONS,
  D_RANGE_PRIORITY_OPTIONS,
  DYNAMIC_RANGE_OPTIONS,
  FILM_SIMULATIONS,
  getSimInfo,
  GRAIN_EFFECT_OPTIONS,
  WHITE_BALANCE_MODES,
  type Recipe,
  type RecipeSettings,
} from "../types/recipe";
import { LatentError } from "./latent/errors";
import { FujiPtpClient, OP_GET_DEVICE_INFO, RESP_OK } from "./latent/ptp-client";
import { requestFujiCamera } from "./latent/request-camera";

const NR_ENCODE: Record<number, number> = {
  [-4]: 0x8000,
  [-3]: 0x7000,
  [-2]: 0x4000,
  [-1]: 0x3000,
  [0]: 0x2000,
  [1]: 0x1000,
  [2]: 0x0000,
  [3]: 0x6000,
  [4]: 0x5000,
};

const NR_DECODE: Record<number, number> = Object.fromEntries(
  Object.entries(NR_ENCODE).map(([k, v]) => [v, Number(k)])
);

export const PROP_USB_MODE = 0xd16e;

export const BANK_PROP = {
  SELECTOR: 0xd18c,
  NAME: 0xd18d,
  DYNAMIC_RANGE: 0xd190,
  D_RANGE_PRIORITY: 0xd191,
  FILM_SIMULATION: 0xd192,
  MONO_WARM_COOL: 0xd193,
  MONO_MAGENTA_GREEN: 0xd194,
  GRAIN_EFFECT: 0xd195,
  COLOR_CHROME: 0xd196,
  COLOR_CHROME_FX_BLUE: 0xd197,
  WHITE_BALANCE: 0xd199,
  WB_SHIFT_R: 0xd19a,
  WB_SHIFT_B: 0xd19b,
  COLOR_TEMP_KELVIN: 0xd19c,
  HIGHLIGHT_TONE: 0xd19d,
  SHADOW_TONE: 0xd19e,
  COLOR: 0xd19f,
  SHARPNESS: 0xd1a0,
  HIGH_ISO_NR: 0xd1a1,
  CLARITY: 0xd1a2,
} as const;

export interface CameraSlotState {
  slot: number;
  name: string;
  simulation: string;
  settings: RecipeSettings;
}

export interface ConnectedCamera {
  model: string;
  usbModeLabel: string;
  canWrite: boolean;
  slots: CameraSlotState[];
  client: FujiPtpClient;
}

export function isWebUsbSupported(): boolean {
  return typeof navigator !== "undefined" && "usb" in navigator;
}

function toSigned16(u16: number): number {
  return u16 > 0x7fff ? u16 - 0x10000 : u16;
}

function toU16(signed: number): number {
  return signed & 0xffff;
}

function decodePtpString(data: Uint8Array | null): string {
  if (!data || data.byteLength === 0) return "";
  const len = data[0];
  if (len === 0) return "";
  let out = "";
  for (let i = 1; i + 1 < data.byteLength && out.length < len - 1; i += 2) {
    const ch = data[i] | (data[i + 1] << 8);
    if (ch === 0) break;
    out += String.fromCharCode(ch);
  }
  return out.trim();
}

function encodePtpString(text: string): Uint8Array {
  const clean = text.replace(/[^\x20-\x7eА-Яа-яЁё]/g, "").slice(0, 15);
  const len = clean.length + 1;
  const buf = new Uint8Array(1 + len * 2);
  buf[0] = len;
  for (let i = 0; i < clean.length; i++) {
    const code = clean.charCodeAt(i);
    buf[1 + i * 2] = code & 0xff;
    buf[2 + i * 2] = (code >> 8) & 0xff;
  }
  return buf;
}

function parseDeviceModel(data: Uint8Array): string {
  try {
    // PTP DeviceInfo: StandardVersion(2) + VendorExtID(4) + VendorExtVer(2) + VendorExtDesc(str) + FunctionalMode(2) + Ops(arr) + Events(arr) + Props(arr) + CaptureFormats(arr) + ImageFormats(arr) + Manufacturer(str) + Model(str)
    let off = 8;
    const skipStr = () => {
      const n = data[off] ?? 0;
      off += 1 + n * 2;
    };
    const skipArr = () => {
      const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
      const count = view.getUint32(off, true);
      off += 4 + count * 2;
    };
    const readStr = () => {
      const n = data[off] ?? 0;
      const s = decodePtpString(data.subarray(off, off + 1 + n * 2));
      off += 1 + n * 2;
      return s;
    };
    skipStr(); // VendorExtDesc
    off += 2; // FunctionalMode
    skipArr(); // Ops
    skipArr(); // Events
    skipArr(); // Props
    skipArr(); // CaptureFormats
    skipArr(); // ImageFormats
    readStr(); // Manufacturer
    const model = readStr();
    return model || "Fujifilm X-Series";
  } catch {
    return "Fujifilm X-Series";
  }
}

export async function connectFujiCamera(): Promise<ConnectedCamera> {
  const { device, transport } = await requestFujiCamera();
  const client = new FujiPtpClient(transport);
  try {
    await client.openSession();
    const infoRes = await client.command(OP_GET_DEVICE_INFO);
    const model =
      infoRes.code === RESP_OK && infoRes.data.byteLength > 20
        ? parseDeviceModel(infoRes.data)
        : device.productName || "Fujifilm Camera";

    const usbModeRaw = await client.getPropU16(PROP_USB_MODE);
    let usbModeLabel = "USB RAW CONV. / BACKUP RESTORE";
    let canWrite = true;
    if (usbModeRaw === null) {
      usbModeLabel = "USB CARD READER (режим чтения карты)";
      canWrite = false;
    } else if (usbModeRaw === 5) {
      usbModeLabel = "USB TETHER SHOOTING";
    } else if (usbModeRaw === 8) {
      usbModeLabel = "USB WEBCAM";
      canWrite = false;
    }

    const slots: CameraSlotState[] = [];
    if (canWrite) {
      for (let slot = 1; slot <= 4; slot++) {
        const s = await readSlot(client, slot);
        if (s) slots.push(s);
      }
    }

    return { model, usbModeLabel, canWrite, slots, client };
  } catch (err) {
    await client.closeSession();
    if (err instanceof LatentError) throw err;
    throw new LatentError("UsbDisconnect", err instanceof Error ? err.message : String(err));
  }
}

export async function readSlot(client: FujiPtpClient, slot: number): Promise<CameraSlotState | null> {
  const selCode = await client.setPropU16(BANK_PROP.SELECTOR, slot);
  if (selCode !== RESP_OK) return null;

  const rawName = await client.getPropRaw(BANK_PROP.NAME);
  const name = decodePtpString(rawName) || `C${slot}`;

  const simRaw = (await client.getPropU16(BANK_PROP.FILM_SIMULATION)) ?? 11;
  const sim = FILM_SIMULATIONS.find((f) => f.ptpCode === simRaw)?.id ?? "CLASSIC_CHROME";

  const drRaw = (await client.getPropU16(BANK_PROP.DYNAMIC_RANGE)) ?? 100;
  const dynamic_range = DYNAMIC_RANGE_OPTIONS.find((d) => d.ptpWire === drRaw)?.id ?? "DR100";

  const drpRaw = (await client.getPropU16(BANK_PROP.D_RANGE_PRIORITY)) ?? 0;
  const d_range_priority = D_RANGE_PRIORITY_OPTIONS.find((d) => d.ptpWire === drpRaw)?.id ?? "OFF";

  const wbRaw = (await client.getPropU16(BANK_PROP.WHITE_BALANCE)) ?? 0x0002;
  const white_balance = WHITE_BALANCE_MODES.find((w) => w.ptpWire === wbRaw)?.id ?? "AUTO";

  const wb_color_temp = (await client.getPropU16(BANK_PROP.COLOR_TEMP_KELVIN)) ?? 5500;
  const wb_shift_r = toSigned16((await client.getPropU16(BANK_PROP.WB_SHIFT_R)) ?? 0);
  const wb_shift_b = toSigned16((await client.getPropU16(BANK_PROP.WB_SHIFT_B)) ?? 0);

  const hiRaw = toSigned16((await client.getPropU16(BANK_PROP.HIGHLIGHT_TONE)) ?? 0);
  const shRaw = toSigned16((await client.getPropU16(BANK_PROP.SHADOW_TONE)) ?? 0);
  const highlight = Math.round((hiRaw / 10) * 2) / 2;
  const shadow = Math.round((shRaw / 10) * 2) / 2;

  const color = Math.round(toSigned16((await client.getPropU16(BANK_PROP.COLOR)) ?? 0) / 10);
  const sharpness = Math.round(toSigned16((await client.getPropU16(BANK_PROP.SHARPNESS)) ?? 0) / 10);
  const nrWire = (await client.getPropU16(BANK_PROP.HIGH_ISO_NR)) ?? 0x2000;
  const high_iso_nr = NR_DECODE[nrWire] ?? 0;
  const clarity = Math.round(toSigned16((await client.getPropU16(BANK_PROP.CLARITY)) ?? 0) / 10);

  const grainRaw = (await client.getPropU16(BANK_PROP.GRAIN_EFFECT)) ?? 1;
  const grain_effect = GRAIN_EFFECT_OPTIONS.find((g) => g.ptpWrite === grainRaw)?.id ?? "OFF";

  const ccRaw = (await client.getPropU16(BANK_PROP.COLOR_CHROME)) ?? 1;
  const color_chrome_effect = COLOR_CHROME_OPTIONS.find((c) => c.ptpWire === ccRaw)?.id ?? "OFF";

  const ccbRaw = (await client.getPropU16(BANK_PROP.COLOR_CHROME_FX_BLUE)) ?? 1;
  const color_chrome_fx_blue = COLOR_CHROME_OPTIONS.find((c) => c.ptpWire === ccbRaw)?.id ?? "OFF";

  const mono_wc = Math.round(toSigned16((await client.getPropU16(BANK_PROP.MONO_WARM_COOL)) ?? 0) / 10);
  const mono_mg = Math.round(toSigned16((await client.getPropU16(BANK_PROP.MONO_MAGENTA_GREEN)) ?? 0) / 10);

  return {
    slot,
    name,
    simulation: sim,
    settings: {
      dynamic_range,
      d_range_priority,
      white_balance,
      wb_color_temp,
      wb_shift_r,
      wb_shift_b,
      highlight,
      shadow,
      color,
      sharpness,
      high_iso_nr,
      clarity,
      grain_effect,
      color_chrome_effect,
      color_chrome_fx_blue,
      mono_wc,
      mono_mg,
    },
  };
}

export async function writeRecipeToSlot(
  client: FujiPtpClient,
  slot: number,
  recipe: Recipe
): Promise<CameraSlotState | null> {
  const selCode = await client.setPropU16(BANK_PROP.SELECTOR, slot);
  if (selCode !== RESP_OK) {
    throw new Error(`Не удалось выбрать слот C${slot} (PTP 0x${selCode.toString(16)})`);
  }

  const s = recipe.settings;
  const simInfo = getSimInfo(recipe.simulation);
  const simCode = simInfo.ptpCode;
  const drWire = DYNAMIC_RANGE_OPTIONS.find((d) => d.id === s.dynamic_range)?.ptpWire ?? 100;
  const drpWire = D_RANGE_PRIORITY_OPTIONS.find((d) => d.id === s.d_range_priority)?.ptpWire ?? 0;
  const wbWire = WHITE_BALANCE_MODES.find((w) => w.id === s.white_balance)?.ptpWire ?? 0x0002;
  const grainWire = GRAIN_EFFECT_OPTIONS.find((g) => g.id === s.grain_effect)?.ptpWrite ?? 1;
  const ccWire = COLOR_CHROME_OPTIONS.find((c) => c.id === s.color_chrome_effect)?.ptpWire ?? 1;
  const ccbWire = COLOR_CHROME_OPTIONS.find((c) => c.id === s.color_chrome_fx_blue)?.ptpWire ?? 1;

  // D-Range Priority OFF must be written before DR/Highlight/Shadow
  const writes: Array<[number, number]> = [
    [BANK_PROP.D_RANGE_PRIORITY, drpWire],
    [BANK_PROP.FILM_SIMULATION, simCode],
    [BANK_PROP.GRAIN_EFFECT, grainWire],
    [BANK_PROP.COLOR_CHROME, ccWire],
    [BANK_PROP.COLOR_CHROME_FX_BLUE, ccbWire],
    [BANK_PROP.WHITE_BALANCE, wbWire],
    [BANK_PROP.WB_SHIFT_R, toU16(s.wb_shift_r)],
    [BANK_PROP.WB_SHIFT_B, toU16(s.wb_shift_b)],
    [BANK_PROP.SHARPNESS, toU16(s.sharpness * 10)],
    [BANK_PROP.HIGH_ISO_NR, NR_ENCODE[s.high_iso_nr] ?? 0x2000],
    [BANK_PROP.CLARITY, toU16(s.clarity * 10)],
  ];

  if (s.white_balance === "COLOR_TEMP") {
    writes.push([BANK_PROP.COLOR_TEMP_KELVIN, Math.max(2500, Math.min(10000, s.wb_color_temp))]);
  }
  if (s.d_range_priority === "OFF") {
    writes.push(
      [BANK_PROP.DYNAMIC_RANGE, drWire],
      [BANK_PROP.HIGHLIGHT_TONE, toU16(Math.round(s.highlight * 10))],
      [BANK_PROP.SHADOW_TONE, toU16(Math.round(s.shadow * 10))]
    );
  }
  if (simInfo.isMonochrome) {
    if (simInfo.supportsMonoToning) {
      writes.push(
        [BANK_PROP.MONO_WARM_COOL, toU16(s.mono_wc * 10)],
        [BANK_PROP.MONO_MAGENTA_GREEN, toU16(s.mono_mg * 10)]
      );
    }
  } else {
    writes.push([BANK_PROP.COLOR, toU16(s.color * 10)]);
  }

  for (const [prop, val] of writes) {
    await client.setPropU16(prop, val);
  }

  // Write custom slot name
  await client.command(0x1016, [BANK_PROP.NAME], encodePtpString(recipe.name));

  return readSlot(client, slot);
}
