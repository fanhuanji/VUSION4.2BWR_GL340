// Host-only substitutions for the SFRs used by src/main.c.
#pragma once
#include <stdint.h>
#define __code
#define __interrupt(n)
static uint8_t P2_1, P2DIR, P0_1, U0DBUF, U0CSR, EA;
