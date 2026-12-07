#ifndef DBC14_PAD_PROTOCOL_H
#define DBC14_PAD_PROTOCOL_H
#include <stdint.h>
#include <stddef.h>
#include <string.h>
#define DBC14_PACKET_SIZE 36
#define DBC14_TIMEOUT_MS 350
typedef struct {
    uint32_t seq;
    uint16_t buttons;
    uint8_t lt, rt;
    int16_t lx, ly, rx, ry;
} dbc14_frame;
static uint16_t dbc14_u16(const uint8_t *p) { return (uint16_t)p[0] | ((uint16_t)p[1]<<8); }
static uint32_t dbc14_u32(const uint8_t *p) { return (uint32_t)dbc14_u16(p) | ((uint32_t)dbc14_u16(p+2)<<16); }
static int dbc14_newer(uint32_t incoming,uint32_t previous) {
    uint32_t delta = incoming - previous;
    return delta != 0 && delta < UINT32_C(0x80000000);
}
static int dbc14_hex(char c) {
    if (c>='0' && c<='9') return c-'0';
    if (c>='a' && c<='f') return c-'a'+10;
    if (c>='A' && c<='F') return c-'A'+10;
    return -1;
}
static int dbc14_token(const char *hex,uint8_t out[16]) {
    if (!hex || strlen(hex)!=32) return 0;
    for (size_t i=0;i<16;i++) {
        int hi=dbc14_hex(hex[i*2]),lo=dbc14_hex(hex[i*2+1]);
        if(hi<0||lo<0) return 0;
        out[i]=(uint8_t)(hi*16+lo);
    }
    return 1;
}
static int dbc14_decode(const uint8_t *p,size_t n,const uint8_t token[16],dbc14_frame *out) {
    if(n!=DBC14_PACKET_SIZE||memcmp(p,"D14P",4)!=0) return 0;
    unsigned diff=0;
    for(size_t i=0;i<16;i++) diff |= p[4+i]^token[i];
    if(diff) return 0;
    out->seq=dbc14_u32(p+20);
    out->buttons=dbc14_u16(p+24)&0xf3ff; /* XInput-defined button bits */
    out->lt=p[26];out->rt=p[27];
    out->lx=(int16_t)dbc14_u16(p+28);out->ly=(int16_t)dbc14_u16(p+30);
    out->rx=(int16_t)dbc14_u16(p+32);out->ry=(int16_t)dbc14_u16(p+34);
    return 1;
}
#endif
