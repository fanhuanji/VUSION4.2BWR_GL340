package io.gl340.ink;

import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import org.junit.Test;

import static org.junit.Assert.*;

public class TransferTest {
    @Test public void planesAreActiveLowAndMsbFirst() {
        int[] pixels = new int[120000];
        Arrays.fill(pixels, InkFrame.WHITE);
        pixels[0] = InkFrame.BLACK;
        pixels[7] = InkFrame.RED;
        pixels[400] = InkFrame.RED;
        pixels[119999] = InkFrame.BLACK;
        InkFrame frame = new InkFrame(pixels, true, true);
        assertEquals(30000, frame.data.length);
        assertEquals(0x7f, frame.data[0] & 255);
        assertEquals(0xfe, frame.data[15000] & 255);
        assertEquals(0x7f, frame.data[15050] & 255);
        assertEquals(0xfe, frame.data[14999] & 255);
        assertEquals(0xff, frame.data[29999] & 255);
        assertThrows(IllegalArgumentException.class, () -> new InkFrame(new int[1], true, true));
    }

    @Test public void previewAndBytesMatchForDitheredPhoto() {
        int[] pixels = new Random(73).ints(120000).toArray();
        InkFrame frame = new InkFrame(pixels, true, true);
        for (int i = 0; i < pixels.length; i++) {
            int mask = 128 >> (i % 8);
            int b = frame.data[i / 8] & mask, r = frame.data[15000 + i / 8] & mask;
            assertTrue(b != 0 || r != 0);
            assertEquals(pixels[i], b == 0 ? InkFrame.BLACK : r == 0 ? InkFrame.RED : InkFrame.WHITE);
        }
    }

    private static class Tag implements EpdTransfer.Link {
        int writes, accepted, reject;
        boolean ready = true, desync, loseAck;
        final byte[] photo = new byte[30000];
        final byte[] received = new byte[30000];

        Tag() { new Random(123).nextBytes(photo); }

        @Override public byte[] exchange(byte[] command) throws IOException {
            int op = command[0] & 255;
            if (op == 0x60) return new byte[]{0,4,4,5,2,2,0x13,3};
            if (op == 0x30 && command[1] == (byte) 0xec) {
                byte[] status = new byte[16];
                status[0] = (byte) (ready ? 64 : 65);
                status[6] = (byte) (ready ? 9 : 1);
                return status;
            }
            if (op == 0x3a) {
                ready = false;
                return new byte[64]; // Legacy firmware without a greeting marker.
            }
            if (op == 0xa6) {
                assertFalse(ready);
                assertEquals(67, command.length);
                ready = true;
                if (++writes == 1) assertArrayEquals(new byte[64], Arrays.copyOfRange(command, 3, 67));
                else {
                    assertEquals(EpdTransfer.crc8(command, 3, 63), command[66]);
                    if (loseAck) throw new IOException("lost");
                    System.arraycopy(command, 3, received, accepted * 60, 60);
                }
                return new byte[]{10};
            }
            assertTrue(ready);
            assertArrayEquals(new byte[]{0x30, (byte) 0xfc}, command);
            ready = false;
            byte[] ack = new byte[16];
            if (writes > 1 && reject-- > 0) ack[12] = 'N';
            else {
                ack[12] = 'A';
                if (writes > 1) accepted++;
            }
            ack[14] = (byte) (accepted + (desync && writes > 1 ? 1 : 0));
            return ack;
        }
        void send() throws IOException {
            new EpdTransfer(this).send(photo, (count, retries) -> assertEquals(accepted, count));
        }
    }

    @Test public void legacyGreetingAndCounterWrap() throws IOException {
        Tag tag = new Tag();
        tag.reject = 1;
        tag.send();
        assertEquals(502, tag.writes);
        assertArrayEquals(tag.photo, tag.received);
    }

    @Test public void rejectsBadResponseBeforeWriting() {
        for (byte[] bad : new byte[][]{null, new byte[1], new byte[8]}) {
            EpdTransfer sender = new EpdTransfer(cmd -> {
                assertEquals(0x60, cmd[0]);
                return bad;
            });
            assertThrows(IOException.class, () -> sender.send(new byte[30000], (n,r) -> fail()));
        }
    }

    @Test public void ackLossOrWrongCountNeverDuplicatesAPacket() {
        Tag tag = new Tag();
        tag.loseAck = true;
        assertThrows(IOException.class, tag::send);
        assertEquals(2, tag.writes);
        Tag wrong = new Tag();
        wrong.desync = true;
        assertThrows(IOException.class, wrong::send);
        assertEquals(2, wrong.writes);
    }

    @Test public void boundedNacks() {
        Tag tag = new Tag();
        tag.reject = 100;
        assertThrows(IOException.class, tag::send);
        assertEquals(6, tag.writes);
    }
}
