package io.gl340.ink;

import java.io.*;
import java.util.*;

public final class Loopback {
    public static void main(String[] args) throws Exception {
        Process receiver = new ProcessBuilder(args[0]).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        HexFormat hex = HexFormat.of();
        byte[] image = new byte[30000];
        new Random(42).nextBytes(image);
        try (PrintWriter out = new PrintWriter(receiver.getOutputStream(), true);
             BufferedReader in = new BufferedReader(new InputStreamReader(receiver.getInputStream()))) {
            EpdTransfer sender = new EpdTransfer(command -> {
                out.println(command.length + " " + HexFormat.ofDelimiter(" ").formatHex(command));
                String reply = in.readLine();
                if (reply == null) throw new IOException("Receiver stopped");
                return hex.parseHex(reply);
            });
            int[] last = new int[2];
            sender.send(image, (count, retries) -> { last[0] = count; last[1] = retries; });
            if (last[0] != 500 || last[1] != 1) throw new AssertionError(Arrays.toString(last));
        } finally {
            if (receiver.waitFor() != 0) throw new AssertionError("Receiver failed");
        }
        System.out.println("OK: 500 ACKs, 1 CRC retry, 1 black plane, 1 red plane, 1 refresh");
    }
}
