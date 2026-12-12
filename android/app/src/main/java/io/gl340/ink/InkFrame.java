package io.gl340.ink;

/** Preview and wire data are generated from the same quantized pixels. */
final class InkFrame {
    static final int WIDTH = 400, HEIGHT = 300;
    static final int PLANE = WIDTH * HEIGHT / 8;
    static final int WHITE = 0xffffffff, BLACK = 0xff000000, RED = 0xffff0000;

    final byte[] data = new byte[2 * PLANE];

    // Mutates the opaque, white-backed ARGB canvas into the exact panel preview.
    InkFrame(int[] pixels, boolean dither, boolean allowRed) {
        if (pixels.length != WIDTH * HEIGHT) throw new IllegalArgumentException("需要 400 × 300 像素");
        // Two rows of RGB error, with padding at both ends to discard edge spill.
        int stride = (WIDTH + 2) * 3;
        int[] errors = new int[2 * stride];
        int[] rgb = new int[3];
        for (int y = 0; y < HEIGHT; y++) {
            int row = (y & 1) * stride;
            int next = stride - row;
            java.util.Arrays.fill(errors, next, next + stride, 0);
            for (int x = 0; x < WIDTH; x++) {
                int i = y * WIDTH + x;
                int offset = (x + 1) * 3;
                for (int c = 0; c < 3; c++) {
                    int channel = (pixels[i] >> (16 - 8 * c)) & 255;
                    rgb[c] = Math.max(0, Math.min(255, channel + errors[row + offset + c] / 16));
                }
                int r = rgb[0], g = rgb[1], b = rgb[2];
                // Nearest of black, white and red in RGB space.
                int color = allowRed && r >= 128 && g + b < 255
                        ? RED : (r + g + b >= 383 ? WHITE : BLACK);
                pixels[i] = color;
                int bit = 0x80 >> (i & 7);
                // EPD_Test in src/main.c documents active-low, black first.
                if (color != BLACK) data[i / 8] |= bit;
                if (color != RED) data[PLANE + i / 8] |= bit;
                if (dither) {
                    for (int c = 0; c < 3; c++) {
                        int error = rgb[c] - ((color >> (16 - 8 * c)) & 255);
                        int pos = offset + c;
                        errors[row + pos + 3] += error * 7;
                        errors[next + pos - 3] += error * 3;
                        errors[next + pos] += error * 5;
                        errors[next + pos + 3] += error;
                    }
                }
            }
        }
    }
}
