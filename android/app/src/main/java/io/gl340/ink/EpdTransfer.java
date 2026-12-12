package io.gl340.ink;

import java.io.IOException;
import java.io.InterruptedIOException;

/** NT3H2111 / NT3H2211 pass-through. One transfer owns the tag until the final ACK. */
final class EpdTransfer {
    static final int PAYLOAD = 60, TOTAL = InkFrame.PLANE * 2 / PAYLOAD;
    private static final int MAX_RETRIES = 4;

    interface Link {
        byte[] exchange(byte[] command) throws IOException;
    }

    interface Progress {
        void update(int accepted, int retries);
    }

    private final Link link;

    EpdTransfer(Link link) {
        this.link = link;
    }

    void send(byte[] image, Progress progress) throws IOException {
        if (image.length != TOTAL * PAYLOAD) throw new IllegalArgumentException("图像长度错误");
        byte[] version = read(new byte[]{0x60}, 8);
        if (version[0] != 0 || version[1] != 4 || version[2] != 4 || version[3] != 5
                || version[4] != 2 || version[5] != 2
                || (version[6] != 0x13 && version[6] != 0x15) || version[7] != 3) {
            throw new IOException("标签不是 NTAG I²C plus");
        }

        waitReady(false);
        // Original cc.bin writes blk0 instead of blk3, so greeting contents are undefined.
        read(new byte[]{0x3a, (byte) 0xf0, (byte) 0xff}, 64);
        byte[] packet = new byte[67];
        packet[0] = (byte) 0xa6;
        packet[1] = (byte) 0xf0;
        packet[2] = (byte) 0xff;
        write(packet); // 64 zero bytes
        byte[] ack = readAck();
        if (ack[12] != 'A' || ack[14] != 0) throw new IOException("固件握手失败");
        int retries = 0;
        for (int i = 0; i < TOTAL; i++) {
            System.arraycopy(image, i * PAYLOAD, packet, 3, PAYLOAD);
            // Reserved bytes 60..62 stay zero, as in the original Android client.
            packet[66] = crc8(packet, 3, 63);
            for (int attempt = 0; ; attempt++) {
                write(packet);
                ack = readAck();
                if (ack[12] == 'A' && ack[14] == (byte) (i + 1)) break;
                if (ack[12] != 'N' || ack[14] != (byte) i) {
                    throw new IOException("第 " + (i + 1) + " 包应答异常");
                }
                if (attempt >= MAX_RETRIES) throw new IOException("反复校验失败，请调整手机位置");
                progress.update(i, ++retries);
            }
            progress.update(i + 1, retries);
        }
        // Older firmware checks RF_FIELD_PRESENT once more before starting refresh.
        pause(350);
    }

    private void write(byte[] packet) throws IOException {
        waitReady(true);
        // Never repeat a write on an ambiguous I/O failure. The MCU has no deduplication.
        byte[] reply = read(packet, 1);
        if (reply[0] != 0x0a) throw new IOException("芯片拒绝写入 SRAM");
    }

    private byte[] readAck() throws IOException {
        waitReady(false);
        return read(new byte[]{0x30, (byte) 0xfc}, 16);
    }

    private void waitReady(boolean writing) throws IOException {
        long start = System.nanoTime();
        byte[] command = {0x30, (byte) 0xec};
        do {
            byte[] status = read(command, 16);
            int direction = status[0] & 0x41;
            if (writing ? direction == 0x41 : direction == 0x40 && (status[6] & 8) != 0) return;
            pause(2);
        } while (System.nanoTime() - start < 3_000_000_000L);
        throw new IOException(writing ? "等待写入超时" : "等待固件响应超时，请检查供电和固件");
    }

    private byte[] read(byte[] command, int size) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        byte[] response = link.exchange(command);
        if (response == null || response.length != size) {
            throw new IOException(String.format("指令 %02X 返回长度异常", command[0]));
        }
        return response;
    }

    private static void pause(int ms) throws InterruptedIOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
    }

    static byte crc8(byte[] bytes, int offset, int length) {
        int crc = 0;
        for (int i = offset; i < offset + length; i++) {
            crc ^= bytes[i] & 255;
            for (int bit = 0; bit < 8; bit++) {
                crc = ((crc << 1) ^ ((crc & 128) == 0 ? 0 : 0x31)) & 255;
            }
        }
        return (byte) crc;
    }
}
