/* Experimental, original localhost XInput 1.3 bridge for offline DBC14 tests.
 * No game binary modifications. One virtual controller. No vibration/audio/keystroke queue.
 * Configure DBC14_PAD_TOKEN (32 hex chars) and DBC14_PAD_PORT per launch. */
#define WIN32_LEAN_AND_MEAN
#include <winsock2.h>
#include <windows.h>
#include <xinput.h>
#include <stdlib.h>
#include "pad_protocol.h"

static INIT_ONCE once = INIT_ONCE_STATIC_INIT;
static CRITICAL_SECTION lock;
static SOCKET socket_fd=INVALID_SOCKET;
static uint8_t token[16];
static XINPUT_STATE state;
static ULONGLONG last_rx;
static uint32_t previous_seq;
static int have_seq, configured, enabled=1;

static BOOL CALLBACK initialize(PINIT_ONCE init,PVOID parameter,PVOID *context) {
    (void)init;(void)parameter;(void)context;
    InitializeCriticalSection(&lock);
    char hex[33],port[8],*end;
    if(GetEnvironmentVariableA("DBC14_PAD_TOKEN",hex,sizeof(hex))!=32 ||
       !dbc14_token(hex,token)) return TRUE;
    DWORD len=GetEnvironmentVariableA("DBC14_PAD_PORT",port,sizeof(port));
    if(!len||len>=sizeof(port))return TRUE;
    unsigned long value=strtoul(port,&end,10);
    if(*end||value<1024||value>65535)return TRUE;
    WSADATA wsa;
    if(WSAStartup(MAKEWORD(2,2),&wsa)!=0)return TRUE;
    socket_fd=socket(AF_INET,SOCK_DGRAM,IPPROTO_UDP);
    if(socket_fd==INVALID_SOCKET){WSACleanup();return TRUE;}
    BOOL exclusive=TRUE;
    if(setsockopt(socket_fd,SOL_SOCKET,SO_EXCLUSIVEADDRUSE,(const char*)&exclusive,sizeof(exclusive))!=0)goto fail;
    struct sockaddr_in address={0};
    address.sin_family=AF_INET;
    address.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
    address.sin_port=htons((u_short)value);
    u_long nonblocking=1;
    if(bind(socket_fd,(struct sockaddr*)&address,sizeof(address))!=0 ||
       ioctlsocket(socket_fd,FIONBIO,&nonblocking)!=0)goto fail;
    configured=1;
    return TRUE;
fail:
    closesocket(socket_fd);socket_fd=INVALID_SOCKET;WSACleanup();
    return TRUE;
}
static void enter(void) {
    InitOnceExecuteOnce(&once,initialize,NULL,NULL);
    EnterCriticalSection(&lock);
}
static void apply(const XINPUT_GAMEPAD *pad) {
    if(memcmp(&state.Gamepad,pad,sizeof(*pad))) {
        state.Gamepad=*pad;
        state.dwPacketNumber++;
    }
}
static void poll(void) {
    if(!configured)return;
    ULONGLONG now=GetTickCount64();
    if(have_seq && now-last_rx>DBC14_TIMEOUT_MS) {
        have_seq=0;
        XINPUT_GAMEPAD zero={0};
        apply(&zero);
    }
    for(int i=0;i<128;i++) {
        uint8_t bytes[128];
        int n=recv(socket_fd,(char*)bytes,sizeof(bytes),0);
        if(n==SOCKET_ERROR) {
            if(WSAGetLastError()==WSAEMSGSIZE)continue;
            break;
        }
        dbc14_frame f;
        if(!dbc14_decode(bytes,(size_t)n,token,&f))continue;
        if(have_seq && !dbc14_newer(f.seq,previous_seq))continue;
        have_seq=1;previous_seq=f.seq;last_rx=now;
        XINPUT_GAMEPAD p={0};
        if(enabled) {
            p.wButtons=f.buttons;p.bLeftTrigger=f.lt;p.bRightTrigger=f.rt;
            p.sThumbLX=f.lx;p.sThumbLY=f.ly;p.sThumbRX=f.rx;p.sThumbRY=f.ry;
        }
        apply(&p);
    }
}
static DWORD active(DWORD index) {
    if(index>=XUSER_MAX_COUNT)return ERROR_BAD_ARGUMENTS;
    return index==0 && configured ? ERROR_SUCCESS : ERROR_DEVICE_NOT_CONNECTED;
}
__declspec(dllexport) DWORD WINAPI XInputGetState(DWORD index,XINPUT_STATE *out) {
    if(!out)return ERROR_BAD_ARGUMENTS;
    enter();DWORD result=active(index);
    if(result==ERROR_SUCCESS){poll();*out=state;}
    LeaveCriticalSection(&lock);return result;
}
__declspec(dllexport) DWORD WINAPI XInputSetState(DWORD index,XINPUT_VIBRATION *vibration) {
    if(!vibration)return ERROR_BAD_ARGUMENTS;
    enter();DWORD result=active(index);LeaveCriticalSection(&lock);
    return result; /* no motors advertised; intentionally no-op */
}
__declspec(dllexport) DWORD WINAPI XInputGetCapabilities(DWORD index,DWORD flags,XINPUT_CAPABILITIES *out) {
    (void)flags;
    if(!out)return ERROR_BAD_ARGUMENTS;
    enter();DWORD result=active(index);
    if(result==ERROR_SUCCESS){
        memset(out,0,sizeof(*out));out->Type=XINPUT_DEVTYPE_GAMEPAD;out->SubType=XINPUT_DEVSUBTYPE_GAMEPAD;
        out->Gamepad.wButtons=0xf3ff;out->Gamepad.bLeftTrigger=255;out->Gamepad.bRightTrigger=255;
        out->Gamepad.sThumbLX=32767;out->Gamepad.sThumbLY=32767;out->Gamepad.sThumbRX=32767;out->Gamepad.sThumbRY=32767;
    }
    LeaveCriticalSection(&lock);return result;
}
__declspec(dllexport) void WINAPI XInputEnable(BOOL on) {
    enter();enabled=!!on;
    if(!enabled){XINPUT_GAMEPAD zero={0};apply(&zero);}
    LeaveCriticalSection(&lock);
}
__declspec(dllexport) DWORD WINAPI XInputGetBatteryInformation(DWORD index,BYTE type,XINPUT_BATTERY_INFORMATION *out) {
    (void)type;
    if(!out)return ERROR_BAD_ARGUMENTS;
    enter();DWORD result=active(index);
    if(result==ERROR_SUCCESS){out->BatteryType=BATTERY_TYPE_WIRED;out->BatteryLevel=BATTERY_LEVEL_FULL;}
    LeaveCriticalSection(&lock);return result;
}
__declspec(dllexport) DWORD WINAPI XInputGetKeystroke(DWORD index,DWORD reserved,PXINPUT_KEYSTROKE out) {
    (void)reserved;
    if(!out)return ERROR_BAD_ARGUMENTS;
    enter();DWORD result=active(index==XUSER_INDEX_ANY?0:index);poll();LeaveCriticalSection(&lock);
    return result==ERROR_SUCCESS?ERROR_EMPTY:result;
}
__declspec(dllexport) DWORD WINAPI XInputGetDSoundAudioDeviceGuids(DWORD index,GUID *render,GUID *capture) {
    enter();DWORD result=active(index);LeaveCriticalSection(&lock);
    if(result==ERROR_SUCCESS){if(render)memset(render,0,sizeof(*render));if(capture)memset(capture,0,sizeof(*capture));}
    return result;
}
BOOL WINAPI DllMain(HINSTANCE h,DWORD reason,LPVOID reserved) {
    (void)reserved;
    if(reason==DLL_PROCESS_ATTACH)DisableThreadLibraryCalls(h);
    return TRUE;
}
