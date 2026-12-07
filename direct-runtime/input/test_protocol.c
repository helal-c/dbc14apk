#include <assert.h>
#include <stdio.h>
#include "pad_protocol.h"
int main(void) {
    uint8_t token[16],p[DBC14_PACKET_SIZE]={0};
    assert(dbc14_token("00112233445566778899aabbccddeeff",token));
    assert(!dbc14_token("00112233445566778899aabbccddeefz",token));
    assert(dbc14_token("00112233445566778899aabbccddeeff",token));
    memcpy(p,"D14P",4);memcpy(p+4,token,16);
    p[20]=5;p[24]=0xff;p[25]=0xff;p[26]=255;p[27]=64;
    p[28]=0x00;p[29]=0x80;p[30]=0xff;p[31]=0x7f;
    p[32]=0x00;p[33]=0xc0;p[34]=0x00;p[35]=0x40;
    dbc14_frame f;
    assert(dbc14_decode(p,sizeof(p),token,&f));
    assert(f.seq==5&&f.buttons==0xf3ff&&f.lt==255&&f.rt==64);
    assert(f.lx==-32768&&f.ly==32767&&f.rx==-16384&&f.ry==16384);
    p[4]^=1;assert(!dbc14_decode(p,sizeof(p),token,&f));p[4]^=1;
    assert(!dbc14_decode(p,sizeof(p)-1,token,&f));
    assert(dbc14_newer(0,UINT32_MAX));assert(!dbc14_newer(5,5));assert(!dbc14_newer(4,5));
    puts("Packet codec, token rejection, axes and sequence rollover passed");
    return 0;
}
