<# :
@echo off
title FujiRecipe USB Bridge (Windows)
echo Starting FujiRecipe USB Bridge on http://127.0.0.1:47123 ...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$s=[IO.File]::ReadAllText('%~f0',[Text.Encoding]::UTF8); iex $s"
pause
exit /b
#>

$cs = @"
using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Runtime.InteropServices;
using System.Text;
using System.Web.Script.Serialization;

namespace FujiBridge {
    [StructLayout(LayoutKind.Sequential)]
    public struct PROPERTYKEY {
        public Guid fmtid;
        public uint pid;
        public PROPERTYKEY(Guid g, uint p) { fmtid = g; pid = p; }
    }

    [StructLayout(LayoutKind.Explicit, Size = 24)]
    public struct PROPVARIANT {
        [FieldOffset(0)] public ushort vt;
        [FieldOffset(8)] public uint ulVal;
        [FieldOffset(8)] public IntPtr ptrVal;
        [FieldOffset(8)] public uint caub_cElems;
        [FieldOffset(16)] public IntPtr caub_pElems;
    }

    [ComImport, Guid("a1567595-4c2f-4574-a6fa-ecef917b9a40"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface IPortableDeviceManager {
        void GetDevices([In, Out, MarshalAs(UnmanagedType.LPArray)] IntPtr[] pPnPDeviceIDs, ref uint pcPnPDeviceIDs);
        void RefreshDeviceList();
        void GetDeviceFriendlyName([In, MarshalAs(UnmanagedType.LPWStr)] string pszPnPDeviceID, [Out, MarshalAs(UnmanagedType.LPArray)] char[] pDeviceFriendlyName, ref uint pcchDeviceFriendlyName);
        void GetDeviceDescription([In, MarshalAs(UnmanagedType.LPWStr)] string pszPnPDeviceID, [Out, MarshalAs(UnmanagedType.LPArray)] char[] pDeviceDescription, ref uint pcchDeviceDescription);
        void GetDeviceManufacturer([In, MarshalAs(UnmanagedType.LPWStr)] string pszPnPDeviceID, [Out, MarshalAs(UnmanagedType.LPArray)] char[] pDeviceManufacturer, ref uint pcchDeviceManufacturer);
        void GetDeviceProperty([In, MarshalAs(UnmanagedType.LPWStr)] string pszPnPDeviceID, [In, MarshalAs(UnmanagedType.LPWStr)] string pszDevicePropertyName, IntPtr pData, ref uint pcbData, ref uint pdwType);
        void GetPrivateDevices([In, Out, MarshalAs(UnmanagedType.LPArray)] IntPtr[] pPnPDeviceIDs, ref uint pcPnPDeviceIDs);
    }

    [ComImport, Guid("625e2df8-6392-4cf0-9ad1-3cfa5f17775c"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface IPortableDevice {
        void Open([In, MarshalAs(UnmanagedType.LPWStr)] string pszPnPDeviceID, [In] IPortableDeviceValues pClientInfo);
        void SendCommand([In] uint dwFlags, [In] IPortableDeviceValues pParameters, [Out] out IPortableDeviceValues ppResults);
        void Content(out IntPtr ppContent);
        void Capabilities(out IntPtr ppCapabilities);
        void Cancel();
        void Close();
        void Advise([In] uint dwFlags, [In] IntPtr pCallback, [In] IPortableDeviceValues pParameters, [Out, MarshalAs(UnmanagedType.LPWStr)] out string ppszCookie);
        void Unadvise([In, MarshalAs(UnmanagedType.LPWStr)] string pszCookie);
        void GetPnPDeviceID([Out, MarshalAs(UnmanagedType.LPWStr)] out string ppszPnPDeviceID);
    }

    [ComImport, Guid("6848f6f2-3155-4f86-b6f5-263eeeab3143"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface IPortableDeviceValues {
        void GetCount([In] ref uint pcelt);
        void GetAt([In] uint index, [Out] out PROPERTYKEY pKey, [Out] out PROPVARIANT pValue);
        void SetValue([In] ref PROPERTYKEY key, [In] ref PROPVARIANT pValue);
        void GetValue([In] ref PROPERTYKEY key, [Out] out PROPVARIANT pValue);
        void SetStringValue([In] ref PROPERTYKEY key, [In, MarshalAs(UnmanagedType.LPWStr)] string Value);
        void GetStringValue([In] ref PROPERTYKEY key, [Out, MarshalAs(UnmanagedType.LPWStr)] out string pValue);
        void SetUnsignedIntegerValue([In] ref PROPERTYKEY key, [In] uint Value);
        void GetUnsignedIntegerValue([In] ref PROPERTYKEY key, [Out] out uint pValue);
        void SetSignedIntegerValue([In] ref PROPERTYKEY key, [In] int Value);
        void GetSignedIntegerValue([In] ref PROPERTYKEY key, [Out] out int pValue);
        void SetUnsignedLargeIntegerValue([In] ref PROPERTYKEY key, [In] ulong Value);
        void GetUnsignedLargeIntegerValue([In] ref PROPERTYKEY key, [Out] out ulong pValue);
        void SetSignedLargeIntegerValue([In] ref PROPERTYKEY key, [In] long Value);
        void GetSignedLargeIntegerValue([In] ref PROPERTYKEY key, [Out] out long pValue);
        void SetFloatValue([In] ref PROPERTYKEY key, [In] float Value);
        void GetFloatValue([In] ref PROPERTYKEY key, [Out] out float pValue);
        void SetErrorValue([In] ref PROPERTYKEY key, [In] int Value);
        void GetErrorValue([In] ref PROPERTYKEY key, [Out] out int pValue);
        void SetKeyValue([In] ref PROPERTYKEY key, [In] ref PROPERTYKEY Value);
        void GetKeyValue([In] ref PROPERTYKEY key, [Out] out PROPERTYKEY pValue);
        void SetBoolValue([In] ref PROPERTYKEY key, [In] int Value);
        void GetBoolValue([In] ref PROPERTYKEY key, [Out] out int pValue);
        void SetIUnknownValue([In] ref PROPERTYKEY key, [In, MarshalAs(UnmanagedType.IUnknown)] object pValue);
        void GetIUnknownValue([In] ref PROPERTYKEY key, [Out, MarshalAs(UnmanagedType.IUnknown)] out object ppValue);
        void SetGuidValue([In] ref PROPERTYKEY key, [In] ref Guid Value);
        void GetGuidValue([In] ref PROPERTYKEY key, [Out] out Guid pValue);
        void SetBufferValue([In] ref PROPERTYKEY key, [In, MarshalAs(UnmanagedType.LPArray, SizeParamIndex = 2)] byte[] pValue, [In] uint cbValue);
        void GetBufferValue([In] ref PROPERTYKEY key, [Out] out IntPtr ppValue, [Out] out uint pcbValue);
        void SetIPortableDeviceValuesValue([In] ref PROPERTYKEY key, [In] IPortableDeviceValues pValue);
        void GetIPortableDeviceValuesValue([In] ref PROPERTYKEY key, [Out] out IPortableDeviceValues ppValue);
        void SetIPortableDevicePropVariantCollectionValue([In] ref PROPERTYKEY key, [In] IPortableDevicePropVariantCollection pValue);
        void GetIPortableDevicePropVariantCollectionValue([In] ref PROPERTYKEY key, [Out] out IPortableDevicePropVariantCollection ppValue);
    }

    [ComImport, Guid("89b2e422-4f1b-4316-bcef-a44afea83eb3"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface IPortableDevicePropVariantCollection {
        void GetCount([Out] out uint pcElems);
        void GetAt([In] uint dwIndex, [Out] out PROPVARIANT pValue);
        void Add([In] ref PROPVARIANT pValue);
        void GetType([Out] out ushort pvt);
        void ChangeType([In] ushort vt);
        void Clear();
        void RemoveAt([In] uint dwIndex);
    }

    public static class WpdPtp {
        static readonly Guid CLSID_PortableDeviceManager = new Guid("0af10cec-2ecd-4b92-9581-34f6ae0637f3");
        static readonly Guid CLSID_PortableDevice = new Guid("f7c0039a-4762-488a-b4b3-760ef9a1ba9b");
        static readonly Guid CLSID_PortableDeviceValues = new Guid("0c15d503-d017-47ce-9016-7b3f978721cc");
        static readonly Guid CLSID_PropVariantCollection = new Guid("08a99e2f-6d6d-4b80-af5a-baf2bcbe4cb9");

        static readonly Guid CAT_COMMON = new Guid("f0422a9c-5dc8-4440-b5bd-5df28835658a");
        static readonly Guid CAT_MTP_EXT = new Guid("4d545058-1a2e-4106-a357-771e0819fc56");

        static PROPERTYKEY WPD_PROPERTY_COMMON_COMMAND_CATEGORY = new PROPERTYKEY(CAT_COMMON, 1001);
        static PROPERTYKEY WPD_PROPERTY_COMMON_COMMAND_ID = new PROPERTYKEY(CAT_COMMON, 1002);
        static PROPERTYKEY WPD_PROPERTY_COMMON_HRESULT = new PROPERTYKEY(CAT_COMMON, 1003);

        static PROPERTYKEY CMD_NO_DATA = new PROPERTYKEY(CAT_MTP_EXT, 12);
        static PROPERTYKEY CMD_READ_PHASE = new PROPERTYKEY(CAT_MTP_EXT, 13);
        static PROPERTYKEY CMD_WRITE_PHASE = new PROPERTYKEY(CAT_MTP_EXT, 14);
        static PROPERTYKEY CMD_READ_DATA = new PROPERTYKEY(CAT_MTP_EXT, 15);
        static PROPERTYKEY CMD_WRITE_DATA = new PROPERTYKEY(CAT_MTP_EXT, 16);
        static PROPERTYKEY CMD_END_TRANSFER = new PROPERTYKEY(CAT_MTP_EXT, 17);

        static PROPERTYKEY PROP_OP_CODE = new PROPERTYKEY(CAT_MTP_EXT, 1001);
        static PROPERTYKEY PROP_OP_PARAMS = new PROPERTYKEY(CAT_MTP_EXT, 1002);
        static PROPERTYKEY PROP_RESP_CODE = new PROPERTYKEY(CAT_MTP_EXT, 1003);
        static PROPERTYKEY PROP_RESP_PARAMS = new PROPERTYKEY(CAT_MTP_EXT, 1004);
        static PROPERTYKEY PROP_CTX = new PROPERTYKEY(CAT_MTP_EXT, 1006);
        static PROPERTYKEY PROP_TOTAL_SIZE = new PROPERTYKEY(CAT_MTP_EXT, 1007);
        static PROPERTYKEY PROP_BYTES_TO_READ = new PROPERTYKEY(CAT_MTP_EXT, 1008);
        static PROPERTYKEY PROP_BYTES_READ = new PROPERTYKEY(CAT_MTP_EXT, 1009);
        static PROPERTYKEY PROP_BYTES_TO_WRITE = new PROPERTYKEY(CAT_MTP_EXT, 1010);
        static PROPERTYKEY PROP_BYTES_WRITTEN = new PROPERTYKEY(CAT_MTP_EXT, 1011);
        static PROPERTYKEY PROP_DATA = new PROPERTYKEY(CAT_MTP_EXT, 1012);

        static IPortableDevice _device;
        static string _deviceName = "";
        static readonly object _sync = new object();

        static IPortableDeviceValues NewValues() {
            return (IPortableDeviceValues)Activator.CreateInstance(Type.GetTypeFromCLSID(CLSID_PortableDeviceValues));
        }

        static IPortableDevicePropVariantCollection NewCollection(int[] pList) {
            var col = (IPortableDevicePropVariantCollection)Activator.CreateInstance(Type.GetTypeFromCLSID(CLSID_PropVariantCollection));
            if (pList != null) {
                foreach (var p in pList) {
                    var pv = new PROPVARIANT { vt = 19 /* VT_UI4 */, ulVal = (uint)p };
                    col.Add(ref pv);
                }
            }
            return col;
        }

        public static string ConnectFirstFuji() {
            lock (_sync) {
                Close();
                var mgr = (IPortableDeviceManager)Activator.CreateInstance(Type.GetTypeFromCLSID(CLSID_PortableDeviceManager));
                mgr.RefreshDeviceList();
                uint count = 0;
                mgr.GetDevices(null, ref count);
                if (count == 0) throw new Exception("No WPD/MTP devices found. Ensure camera is on and connected via USB.");
                var ptrs = new IntPtr[count];
                mgr.GetDevices(ptrs, ref count);
                var ids = new string[count];
                for (int i = 0; i < count; i++) {
                    if (ptrs[i] != IntPtr.Zero) {
                        ids[i] = Marshal.PtrToStringUni(ptrs[i]);
                        Marshal.FreeCoTaskMem(ptrs[i]);
                    }
                }

                string targetId = null;
                foreach (var id in ids) {
                    if (id != null && (id.IndexOf("vid_04cb", StringComparison.OrdinalIgnoreCase) >= 0 || id.IndexOf("fuji", StringComparison.OrdinalIgnoreCase) >= 0)) {
                        targetId = id;
                        break;
                    }
                }
                if (targetId == null) targetId = ids[0];

                uint len = 256;
                var nameBuf = new char[len];
                try {
                    mgr.GetDeviceFriendlyName(targetId, nameBuf, ref len);
                    _deviceName = new string(nameBuf, 0, Math.Max(0, (int)len - 1)).Trim('\0', ' ');
                } catch { _deviceName = "Fujifilm Camera"; }

                var dev = (IPortableDevice)Activator.CreateInstance(Type.GetTypeFromCLSID(CLSID_PortableDevice));
                var clientInfo = NewValues();
                dev.Open(targetId, clientInfo);
                _device = dev;
                return _deviceName;
            }
        }

        public static void Close() {
            lock (_sync) {
                if (_device != null) {
                    try { _device.Close(); } catch { }
                    _device = null;
                }
                _deviceName = "";
            }
        }

        static string DumpKeys(IPortableDeviceValues v) {
            uint c = 0; v.GetCount(ref c);
            var sb = new StringBuilder();
            for (uint i = 0; i < c; i++) {
                PROPERTYKEY k; PROPVARIANT pv;
                v.GetAt(i, out k, out pv);
                sb.AppendFormat("[{0}] {1} pid={2} vt={3} ul=0x{4:X}; ", i, k.fmtid, k.pid, pv.vt, pv.ulVal);
            }
            return sb.ToString();
        }

        public static Dictionary<string, object> ExecuteCommand(int opcode, int[] opParams, byte[] writeData, bool expectRead) {
            lock (_sync) {
                if (_device == null) ConnectFirstFuji();
                var cmdParams = NewValues();
                var cat = CAT_MTP_EXT;
                if (writeData != null && writeData.Length > 0) {
                    cmdParams.SetGuidValue(ref WPD_PROPERTY_COMMON_COMMAND_CATEGORY, ref cat);
                    cmdParams.SetUnsignedIntegerValue(ref WPD_PROPERTY_COMMON_COMMAND_ID, CMD_WRITE_PHASE.pid);
                    cmdParams.SetUnsignedIntegerValue(ref PROP_OP_CODE, (uint)opcode);
                    cmdParams.SetIPortableDevicePropVariantCollectionValue(ref PROP_OP_PARAMS, NewCollection(opParams));
                    cmdParams.SetUnsignedIntegerValue(ref PROP_TOTAL_SIZE, (uint)writeData.Length);

                    IPortableDeviceValues res1;
                    _device.SendCommand(0, cmdParams, out res1);
                    string ctx = "";
                    try { res1.GetStringValue(ref PROP_CTX, out ctx); } catch { ctx = ""; }
                    if (string.IsNullOrEmpty(ctx)) {
                        uint rc = 0x2002;
                        try { res1.GetUnsignedIntegerValue(ref PROP_RESP_CODE, out rc); } catch { }
                        return new Dictionary<string, object> {
                            { "code", (int)rc },
                            { "dataBase64", "" },
                            { "params", new int[0] }
                        };
                    }

                    var wParams = NewValues();
                    wParams.SetGuidValue(ref WPD_PROPERTY_COMMON_COMMAND_CATEGORY, ref cat);
                    wParams.SetUnsignedIntegerValue(ref WPD_PROPERTY_COMMON_COMMAND_ID, CMD_WRITE_DATA.pid);
                    wParams.SetStringValue(ref PROP_CTX, ctx);
                    wParams.SetUnsignedIntegerValue(ref PROP_BYTES_TO_WRITE, (uint)writeData.Length);
                    wParams.SetBufferValue(ref PROP_DATA, writeData, (uint)writeData.Length);
                    IPortableDeviceValues res2;
                    _device.SendCommand(0, wParams, out res2);

                    var endParams = NewValues();
                    endParams.SetGuidValue(ref WPD_PROPERTY_COMMON_COMMAND_CATEGORY, ref cat);
                    endParams.SetUnsignedIntegerValue(ref WPD_PROPERTY_COMMON_COMMAND_ID, CMD_END_TRANSFER.pid);
                    endParams.SetStringValue(ref PROP_CTX, ctx);
                    IPortableDeviceValues res3;
                    _device.SendCommand(0, endParams, out res3);

                    uint respCode = 0x2001;
                    try { res3.GetUnsignedIntegerValue(ref PROP_RESP_CODE, out respCode); } catch { }
                    return new Dictionary<string, object> {
                        { "code", (int)respCode },
                        { "params", new int[0] },
                        { "dataBase64", "" }
                    };
                } else if (expectRead) {
                    cmdParams.SetGuidValue(ref WPD_PROPERTY_COMMON_COMMAND_CATEGORY, ref cat);
                    cmdParams.SetUnsignedIntegerValue(ref WPD_PROPERTY_COMMON_COMMAND_ID, CMD_READ_PHASE.pid);
                    cmdParams.SetUnsignedIntegerValue(ref PROP_OP_CODE, (uint)opcode);
                    cmdParams.SetIPortableDevicePropVariantCollectionValue(ref PROP_OP_PARAMS, NewCollection(opParams));

                    IPortableDeviceValues res1;
                    _device.SendCommand(0, cmdParams, out res1);
                    string ctx = null;
                    uint totalSize = 0;
                    try { res1.GetStringValue(ref PROP_CTX, out ctx); } catch { }
                    try { res1.GetUnsignedIntegerValue(ref PROP_TOTAL_SIZE, out totalSize); } catch { }

                    byte[] dataBytes = new byte[0];
                    uint respCode = 0x2001;
                    if (!string.IsNullOrEmpty(ctx)) {
                        if (totalSize > 0) {
                            var rParams = NewValues();
                            rParams.SetGuidValue(ref WPD_PROPERTY_COMMON_COMMAND_CATEGORY, ref cat);
                            rParams.SetUnsignedIntegerValue(ref WPD_PROPERTY_COMMON_COMMAND_ID, CMD_READ_DATA.pid);
                            rParams.SetStringValue(ref PROP_CTX, ctx);
                            rParams.SetUnsignedIntegerValue(ref PROP_BYTES_TO_READ, totalSize);
                            var preAlloc = new byte[totalSize];
                            rParams.SetBufferValue(ref PROP_DATA, preAlloc, totalSize);
                            IPortableDeviceValues res2;
                            _device.SendCommand(0, rParams, out res2);
                            IntPtr bufPtr;
                            uint bufLen;
                            try {
                                res2.GetBufferValue(ref PROP_DATA, out bufPtr, out bufLen);
                            } catch (Exception ex) {
                                throw new Exception(ex.Message + " | res1=" + DumpKeys(res1) + " | res2=" + DumpKeys(res2));
                            }
                            dataBytes = new byte[bufLen];
                            Marshal.Copy(bufPtr, dataBytes, 0, (int)bufLen);
                            Marshal.FreeCoTaskMem(bufPtr);
                        }
                        var endParams = NewValues();
                        endParams.SetGuidValue(ref WPD_PROPERTY_COMMON_COMMAND_CATEGORY, ref cat);
                        endParams.SetUnsignedIntegerValue(ref WPD_PROPERTY_COMMON_COMMAND_ID, CMD_END_TRANSFER.pid);
                        endParams.SetStringValue(ref PROP_CTX, ctx);
                        IPortableDeviceValues res3;
                        _device.SendCommand(0, endParams, out res3);
                        try { res3.GetUnsignedIntegerValue(ref PROP_RESP_CODE, out respCode); } catch { }
                    } else {
                        try { res1.GetUnsignedIntegerValue(ref PROP_RESP_CODE, out respCode); } catch { }
                    }
                    return new Dictionary<string, object> {
                        { "code", (int)respCode },
                        { "params", new int[0] },
                        { "dataBase64", Convert.ToBase64String(dataBytes) }
                    };
                } else {
                    cmdParams.SetGuidValue(ref WPD_PROPERTY_COMMON_COMMAND_CATEGORY, ref cat);
                    cmdParams.SetUnsignedIntegerValue(ref WPD_PROPERTY_COMMON_COMMAND_ID, CMD_NO_DATA.pid);
                    cmdParams.SetUnsignedIntegerValue(ref PROP_OP_CODE, (uint)opcode);
                    cmdParams.SetIPortableDevicePropVariantCollectionValue(ref PROP_OP_PARAMS, NewCollection(opParams));
                    IPortableDeviceValues res1;
                    _device.SendCommand(0, cmdParams, out res1);
                    uint respCode = 0x2001;
                    try { res1.GetUnsignedIntegerValue(ref PROP_RESP_CODE, out respCode); } catch { }
                    return new Dictionary<string, object> {
                        { "code", (int)respCode },
                        { "params", new int[0] },
                        { "dataBase64", "" }
                    };
                }
            }
        }
    }
}
"@

Add-Type -TypeDefinition $cs -ReferencedAssemblies System.Web.Extensions
$json = New-Object System.Web.Script.Serialization.JavaScriptSerializer
$listener = New-Object System.Net.HttpListener
$listener.Prefixes.Add("http://127.0.0.1:47123/")
$listener.Start()
Write-Host "FujiBridge ready on http://127.0.0.1:47123/ (Leave this window open)" -ForegroundColor Green

while ($listener.IsListening) {
    $ctx = $listener.GetContext()
    $req = $ctx.Request
    $res = $ctx.Response
    $res.Headers.Add("Access-Control-Allow-Origin", "*")
    $res.Headers.Add("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
    $res.Headers.Add("Access-Control-Allow-Headers", "Content-Type")
    $res.Headers.Add("Access-Control-Allow-Private-Network", "true")

    if ($req.HttpMethod -eq "OPTIONS") {
        $res.StatusCode = 204
        $res.Close()
        continue
    }

    try {
        $path = $req.Url.AbsolutePath
        $payload = $null
        if ($path -eq "/ping") {
            $payload = @{ ok = $true; version = 1 }
        } elseif ($path -eq "/connect") {
            $name = [FujiBridge.WpdPtp]::ConnectFirstFuji()
            $payload = @{ ok = $true; model = $name }
        } elseif ($path -eq "/disconnect") {
            [FujiBridge.WpdPtp]::Close()
            $payload = @{ ok = $true }
        } elseif ($path -eq "/command") {
            $sr = New-Object IO.StreamReader($req.InputStream, [Text.Encoding]::UTF8)
            $body = $sr.ReadToEnd()
            $obj = $json.DeserializeObject($body)
            $opcode = [int]$obj["opcode"]
            $rawParams = $obj["params"]
            $opParams = New-Object System.Collections.Generic.List[int]
            if ($rawParams -ne $null) { foreach ($p in $rawParams) { $opParams.Add([int]$p) } }
            $b64 = [string]$obj["dataBase64"]
            $writeBytes = if ($b64) { [Convert]::FromBase64String($b64) } else { $null }
            $expectRead = [bool]$obj["expectRead"]
            $payload = [FujiBridge.WpdPtp]::ExecuteCommand($opcode, $opParams.ToArray(), $writeBytes, $expectRead)
        } else {
            $res.StatusCode = 404
            $payload = @{ error = "Not found" }
        }
        $bytes = [Text.Encoding]::UTF8.GetBytes($json.Serialize($payload))
        $res.ContentType = "application/json; charset=utf-8"
        $res.OutputStream.Write($bytes, 0, $bytes.Length)
    } catch {
        $res.StatusCode = 500
        $errBytes = [Text.Encoding]::UTF8.GetBytes($json.Serialize(@{ error = $_.Exception.Message }))
        $res.ContentType = "application/json; charset=utf-8"
        $res.OutputStream.Write($errBytes, 0, $errBytes.Length)
    } finally {
        $res.Close()
    }
}
