/* Actual D3D9 device/Present probe; offline, synthetic pixels only. */
#define COBJMACROS
#include <windows.h>
#include <d3d9.h>
#include <stdio.h>
#include <string.h>
#include <ctype.h>
static int software(const char *name){
    char s[512];size_t n=strlen(name);if(n>=sizeof(s))n=sizeof(s)-1;
    for(size_t i=0;i<n;i++)s[i]=(char)tolower((unsigned char)name[i]);
    s[n]=0;
    return strstr(s,"llvmpipe")||strstr(s,"lavapipe")||strstr(s,"swiftshader")||
           strstr(s,"software")||strstr(s,"basic render")||strstr(s,"microsoft basic");
}
int main(void){
    int status=1;HWND window=NULL;IDirect3D9 *d3d=NULL;IDirect3DDevice9 *dev=NULL;
    HMODULE mod=LoadLibraryW(L"d3d9.dll");
    if(!mod){puts("D3D9_LOAD_FAILED");return 2;}
    typedef IDirect3D9 *(WINAPI *Create9)(UINT);
    Create9 create9=(Create9)(void*)GetProcAddress(mod,"Direct3DCreate9");
    if(!create9||!(d3d=create9(D3D_SDK_VERSION))){puts("D3D9_INIT_FAILED");goto done;}
    D3DADAPTER_IDENTIFIER9 adapter;ZeroMemory(&adapter,sizeof(adapter));
    if(FAILED(IDirect3D9_GetAdapterIdentifier(d3d,D3DADAPTER_DEFAULT,0,&adapter))){puts("D3D9_ADAPTER_FAILED");goto done;}
    printf("Adapter: %s (vendor=%04lx device=%04lx)\n",adapter.Description,(unsigned long)adapter.VendorId,(unsigned long)adapter.DeviceId);
    if(software(adapter.Description)||software(adapter.Driver)){puts("SOFTWARE_ADAPTER_REJECTED");goto done;}
    WNDCLASSW wc;ZeroMemory(&wc,sizeof(wc));
    wc.lpfnWndProc=DefWindowProcW;wc.hInstance=GetModuleHandleW(NULL);wc.lpszClassName=L"DirectGraphicsProbe";
    if(!RegisterClassW(&wc))goto done;
    window=CreateWindowW(wc.lpszClassName,L"DBC14 GPU test",WS_OVERLAPPEDWINDOW|WS_VISIBLE,20,20,340,260,NULL,NULL,wc.hInstance,NULL);
    if(!window)goto done;
    D3DPRESENT_PARAMETERS pp;ZeroMemory(&pp,sizeof(pp));pp.Windowed=TRUE;pp.SwapEffect=D3DSWAPEFFECT_DISCARD;
    pp.hDeviceWindow=window;pp.BackBufferFormat=D3DFMT_UNKNOWN;pp.BackBufferWidth=320;pp.BackBufferHeight=240;
    pp.PresentationInterval=D3DPRESENT_INTERVAL_IMMEDIATE;
    HRESULT hr=IDirect3D9_CreateDevice(d3d,0,D3DDEVTYPE_HAL,window,D3DCREATE_HARDWARE_VERTEXPROCESSING,&pp,&dev);
    if(FAILED(hr)){printf("D3D9_CREATE_FAILED %08lx\n",(unsigned long)hr);goto done;}
    for(int i=0;i<12;i++){
        MSG message;while(PeekMessageW(&message,NULL,0,0,PM_REMOVE)){TranslateMessage(&message);DispatchMessageW(&message);}
        hr=IDirect3DDevice9_Clear(dev,0,NULL,D3DCLEAR_TARGET,D3DCOLOR_XRGB(35+i*9,95,140),1,0);
        if(FAILED(hr))goto done;
        hr=IDirect3DDevice9_Present(dev,NULL,NULL,NULL,NULL);
        if(FAILED(hr)){printf("D3D9_PRESENT_FAILED %08lx\n",(unsigned long)hr);goto done;}
        Sleep(16);
    }
    puts("DBC14_D3D9_PRESENT_PASS");status=0;
done:
    if(dev)IDirect3DDevice9_Release(dev);
    if(d3d)IDirect3D9_Release(d3d);
    if(window)DestroyWindow(window);
    FreeLibrary(mod);return status;
}
