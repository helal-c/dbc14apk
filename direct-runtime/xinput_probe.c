/* Standalone Windows XInput acceptance probe; no game files or code.
   Run with the game closed. Reports physical/virtual controller events as they arrive. */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <xinput.h>
#include <stdio.h>
#include <stdlib.h>

typedef DWORD (WINAPI *get_state_fn)(DWORD, XINPUT_STATE *);
int main(int argc, char **argv) {
    int seconds = argc > 1 ? atoi(argv[1]) : 20;
    if (seconds < 1 || seconds > 120) seconds = 20;
    HMODULE dll = LoadLibraryW(L"xinput1_3.dll");
    if (!dll) dll = LoadLibraryW(L"xinput1_4.dll");
    if (!dll) { puts("No XInput library"); return 2; }
    get_state_fn get_state = (get_state_fn)GetProcAddress(dll, "XInputGetState");
    if (!get_state) { FreeLibrary(dll); return 2; }
    ULONGLONG start = GetTickCount64();
    SHORT lo[4] = {0}, hi[4] = {0};
    BYTE max_l = 0, max_r = 0;
    WORD buttons = 0;
    int connected = 0, combo = 0, events = 0;
    DWORD last = 0xffffffff;
    puts("Move both sticks through every direction, then hold a trigger and move RS.");
    puts("Player 1, t_ms,packet,LX,LY,RX,RY,LT,RT,buttons");
    while (GetTickCount64()-start < (ULONGLONG)seconds*1000) {
        XINPUT_STATE s = {0};
        if (get_state(0, &s) == ERROR_SUCCESS) {
            connected = 1;
            SHORT a[] = {s.Gamepad.sThumbLX,s.Gamepad.sThumbLY,s.Gamepad.sThumbRX,s.Gamepad.sThumbRY};
            for (int i=0;i<4;i++) { if(a[i]<lo[i])lo[i]=a[i]; if(a[i]>hi[i])hi[i]=a[i]; }
            BYTE l=s.Gamepad.bLeftTrigger, r=s.Gamepad.bRightTrigger;
            if(l>max_l)max_l=l;
            if(r>max_r)max_r=r;
            buttons |= s.Gamepad.wButtons;
            if((l>64||r>64) && (abs(a[2])>12000||abs(a[3])>12000)) combo=1;
            if(s.dwPacketNumber != last) {
                last=s.dwPacketNumber;events++;
                printf("%llu,%lu,%d,%d,%d,%d,%u,%u,%u\n",
                       (unsigned long long)(GetTickCount64()-start),(unsigned long)last,
                       a[0],a[1],a[2],a[3],l,r,s.Gamepad.wButtons);
                fflush(stdout);
            }
        }
        Sleep(5);
    }
    printf("connected=%d events=%d combo=%d LT=%u RT=%u buttons=%u\n",connected,events,combo,max_l,max_r,buttons);
    int axes_ok=1;
    for(int i=0;i<4;i++){printf("axis%d min=%d max=%d\n",i,lo[i],hi[i]);if(lo[i]>-20000||hi[i]<20000)axes_ok=0;}
    FreeLibrary(dll);
    return connected && axes_ok && combo && max_l>=200 && max_r>=200 ? 0:1;
}
