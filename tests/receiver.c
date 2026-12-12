// Simulate NTAG pass-through around the actual firmware state machine.
#include <assert.h>
#include <stdio.h>
#include <string.h>
#define main device_main
#include "../src/main.c"
#undef main

static uint8_t sram[64], ns = 1, nc;
static int black, red, refreshed, corrupted;

void delayMs(uint16_t ms) { (void)ms; }
void time_init(void) {}
void halPowerClkMgmtSetMainClkSrc(uint8_t src) {}
void NfcFlash_IoInit(void) {}
void NfcFlash_Pwr(bool enable) {}
bool Flash_CheckId(void) { return true; }
bool Flash_ReleasePowerDown(void) { return true; }
void I2C_init(void) {}
void Epd_Init(void) {}
void Epd_ClearDisplay(uint8_t b, uint8_t r) {}
void Epd_Deinit(void) {}
void Epd_BeginBlack(void) { assert(receivedSeg == 0); black++; }
void Epd_BeginRed(void) { assert(receivedSeg == 250); red++; }
void Epd_Refresh(void) { assert(receivedSeg == 500); refreshed++; }
bool Nfc_SetFdPin(uint8_t on, uint8_t off) { return true; }
bool Nfc_I2cLock(bool enable) { return true; }
bool Nfc_IsFieldActive(void) { return ns & 1; }
bool Nfc_DirSet(bool write) { nc = (nc & 0x40) | write; return true; }
bool Nfc_ConfigurePassThru(bool enable) { nc = (nc & 1) | (enable ? 64 : 0); return true; }
bool Nfc_ReadReg(uint8_t mem, uint8_t reg, uint8_t *value) {
    assert(mem == 0xfe && reg == 6);
    *value = ns;
    return true;
}
bool Nfc_MemWriteBlk(uint8_t addr, const uint8_t *data) {
    assert(addr == 0xfb && nc == 0x40 && ns == 1);
    memcpy(sram + 48, data, 16);
    ns |= 8;
    return true;
}
bool Nfc_MemReadBlk(uint8_t addr, uint8_t *data) {
    assert(addr >= 0xf8 && addr <= 0xfb && nc == 0x41 && ns == 17);
    memcpy(data, sram + (addr - 0xf8) * 16, 16);
    if (addr == 0xfb) ns &= ~16;
    return true;
}

int main(void) {
    unsigned length, byte;
    uint8_t cmd[67];
    memset(g_nfcBuf.buf, 0xaa, sizeof g_nfcBuf.buf);
    while (scanf("%u", &length) == 1) {
        assert(length > 0 && length <= sizeof cmd);
        for (unsigned i = 0; i < length; i++) {
            if (scanf("%x", &byte) != 1) return 2;
            cmd[i] = (uint8_t)byte;
        }
        for (int i = 0; i < 5; i++) Nfc_Fsm();
        if (cmd[0] == 0x60) {
            printf("0004040502021503");
        } else if (cmd[0] == 0x30 && cmd[1] == 0xec) {
            printf("%02x0000000000%02x000000000000000000", nc, ns);
        } else if (cmd[0] == 0xa6) {
            assert(length == 67 && cmd[1] == 0xf0 && cmd[2] == 0xff && nc == 0x41 && ns == 1);
            memcpy(sram, cmd + 3, 64);
            if (receivedSeg == 250 && !corrupted) {
                sram[0] ^= 1;
                corrupted++;
            }
            ns |= 16;
            printf("0a");
        } else {
            assert(nc == 0x40 && ns == 9);
            int greeting = cmd[0] == 0x3a && cmd[1] == 0xf0 && cmd[2] == 0xff;
            if (greeting) assert(sram[60] == 'A' && sram[62] == 0);
            else assert(cmd[0] == 0x30 && cmd[1] == 0xfc);
            for (int i = greeting ? 0 : 48; i < 64; i++) printf("%02x", sram[i]);
            ns &= ~8;
        }
        puts("");
        fflush(stdout);
    }
    ns = 0; // RF loss just after the last ACK.
    Nfc_Fsm();
    Nfc_Fsm();
    assert(black == 1 && red == 1 && refreshed == 1 && corrupted == 1);
    return 0;
}
