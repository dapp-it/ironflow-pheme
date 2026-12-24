// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The other side of a client's connection, on the loopback address: just enough of a protocol for the client's real call to end well. It logs nothing itself. */
final class Loopback implements AutoCloseable {

    /** One connection, until the client is done. */
    interface Talk {
        void with(DataInputStream in, DataOutputStream out, List<String> heard) throws IOException;
    }

    final List<String> heard = new CopyOnWriteArrayList<>();
    private final ServerSocket door;

    private Loopback(Talk talk) throws IOException {
        door = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!door.isClosed()) {
                try {
                    Socket client = door.accept();
                    Thread.ofVirtual().start(() -> {
                        try (client) {
                            talk.with(new DataInputStream(new BufferedInputStream(client.getInputStream())), new DataOutputStream(client.getOutputStream()), heard);
                        } catch (EOFException | SocketException gone) {
                            // the client hung up
                        } catch (IOException e) {
                            heard.add("broken: " + e);
                        }
                    });
                } catch (IOException closed) {
                    return;
                }
            }
        });
    }

    int port() {
        return door.getLocalPort();
    }

    String http() {
        return "http://127.0.0.1:" + port();
    }

    @Override
    public void close() throws IOException {
        door.close();
    }

    /** HTTP/1.1: every request gets 200, {@code json} and a session cookie. */
    static Loopback http(String json, String session) throws IOException {
        return http(json, session, 0);
    }

    /** The same, once it has hung up on the first {@code refused} requests. */
    static Loopback http(String json, String session, int refused) throws IOException {
        return new Loopback((in, out, heard) -> {
            for (String line = line(in); !line.isEmpty(); line = line(in)) {
                StringBuilder head = new StringBuilder(line);
                int length = 0;
                boolean chunked = false;
                for (String header = line(in); !header.isEmpty(); header = line(in)) {
                    head.append('\n').append(header);
                    String low = header.toLowerCase(java.util.Locale.ROOT);
                    if (low.startsWith("content-length:")) {
                        length = Integer.parseInt(low.substring(15).strip());
                    }
                    if (low.startsWith("expect:")) {
                        out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    }
                    chunked |= low.startsWith("transfer-encoding:");
                }
                byte[] body = in.readNBytes(length);
                for (int size = chunked ? Integer.parseInt(line(in), 16) : 0; size > 0; size = Integer.parseInt(line(in), 16)) {
                    body = in.readNBytes(size);
                    line(in);
                }
                if (chunked) {
                    line(in);
                }
                heard.add(head + "\n\n" + new String(body, StandardCharsets.UTF_8));
                if (heard.size() <= refused) {
                    return;
                }
                byte[] answer = json.getBytes(StandardCharsets.UTF_8);
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nSet-Cookie: session=" + session + "\r\nContent-Length: " + answer.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                if (!line.startsWith("HEAD ")) {
                    out.write(answer);
                }
                out.flush();
            }
        });
    }

    private static String line(DataInputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int one = in.read(); one != '\n'; one = in.read()) {
            if (one < 0) {
                return "";
            }
            if (one != '\r') {
                line.write(one);
            }
        }
        return line.toString(StandardCharsets.ISO_8859_1);
    }

    /** PostgreSQL's protocol 3: the password is asked for in clear, and every statement changes one row. */
    static Loopback postgres() throws IOException {
        return new Loopback((in, out, heard) -> {
            int length = in.readInt();
            int what = in.readInt();
            while (what == 80877103 || what == 80877104) {   // may we speak TLS, GSS? no
                out.writeByte('N');
                length = in.readInt();
                what = in.readInt();
            }
            in.readNBytes(length - 8);
            postgres(out, 'R', new byte[] {0, 0, 0, 3});
            in.readByte();
            heard.add("password " + new String(in.readNBytes(in.readInt() - 4), StandardCharsets.UTF_8).replace("\0", ""));
            postgres(out, 'R', new byte[4]);
            for (String setting : List.of("server_version\00016.4\0", "client_encoding\0UTF8\0", "DateStyle\0ISO, MDY\0", "standard_conforming_strings\0on\0",
                    "integer_datetimes\0on\0", "TimeZone\0UTC\0")) {
                postgres(out, 'S', setting.getBytes(StandardCharsets.UTF_8));
            }
            postgres(out, 'K', new byte[8]);
            postgres(out, 'Z', new byte[] {'I'});
            while (true) {
                char type = (char) in.readByte();
                byte[] body = in.readNBytes(in.readInt() - 4);
                heard.add(type + " " + new String(body, StandardCharsets.UTF_8));
                switch (type) {
                    case 'Q' -> {
                        postgres(out, 'C', "UPDATE 1\0".getBytes(StandardCharsets.UTF_8));
                        postgres(out, 'Z', new byte[] {'I'});
                    }
                    case 'P' -> postgres(out, '1', new byte[0]);
                    case 'B' -> postgres(out, '2', new byte[0]);
                    case 'C' -> postgres(out, '3', new byte[0]);
                    case 'D' -> postgres(out, 'n', new byte[0]);
                    case 'E' -> postgres(out, 'C', "UPDATE 1\0".getBytes(StandardCharsets.UTF_8));
                    case 'S' -> postgres(out, 'Z', new byte[] {'I'});
                    case 'X' -> {
                        return;
                    }
                    default -> {
                        // a flush: nothing to say
                    }
                }
                out.flush();
            }
        });
    }

    private static void postgres(DataOutputStream out, char type, byte[] body) throws IOException {
        out.writeByte(type);
        out.writeInt(body.length + 4);
        out.write(body);
    }

    private static final Pattern VARIABLE = Pattern.compile("@@(?:session\\.|global\\.)?(\\w+)(?:\\s+AS\\s+`?(\\w+)`?)?", Pattern.CASE_INSENSITIVE);
    private static final Map<String, String> VARIABLES = Map.of("version_comment", "loopback", "transaction_isolation", "REPEATABLE-READ", "max_allowed_packet", "65535000",
            "time_zone", "UTC", "system_time_zone", "UTC", "sql_mode", "", "license", "GPL");

    /** MySQL's protocol 10: every login is right, a SELECT of variables gets them, every other statement is done. */
    static Loopback mysql() throws IOException {
        return new Loopback((in, out, heard) -> {
            ByteArrayOutputStream hello = new ByteArrayOutputStream();
            hello.writeBytes("\n8.4.0\0".getBytes(StandardCharsets.US_ASCII));
            hello.writeBytes(new byte[] {1, 0, 0, 0, 'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 0});
            int can = 0x1 | 0x2 | 0x4 | 0x8 | 0x200 | 0x2000 | 0x8000 | 0x80000;   // long password, found rows, long flag, database, 4.1, transactions, secure, plugins
            hello.writeBytes(new byte[] {(byte) can, (byte) (can >> 8), 45, 2, 0, (byte) (can >> 16), (byte) (can >> 24), 21});
            hello.writeBytes(new byte[10]);
            hello.writeBytes("ijklmnopqrst\0mysql_native_password\0".getBytes(StandardCharsets.US_ASCII));
            mysql(out, 0, hello.toByteArray());
            heard.add("login " + new String(mysql(in), StandardCharsets.UTF_8));
            mysql(out, 2, new byte[] {0, 0, 0, 2, 0, 0, 0});
            while (true) {
                byte[] command = mysql(in);
                if (command.length == 0 || command[0] == 1) {
                    return;
                }
                String text = new String(command, 1, command.length - 1, StandardCharsets.UTF_8);
                heard.add(command[0] + " " + text);
                Matcher asked = VARIABLE.matcher(text);
                if (command[0] != 3 || !text.toUpperCase(java.util.Locale.ROOT).contains("SELECT") || !asked.find()) {
                    mysql(out, 1, new byte[] {0, 0, 0, 2, 0, 0, 0});
                    continue;
                }
                List<byte[]> columns = new java.util.ArrayList<>();
                ByteArrayOutputStream row = new ByteArrayOutputStream();
                do {
                    ByteArrayOutputStream column = new ByteArrayOutputStream();
                    for (String name : List.of("def", "", "", "", asked.group(2) == null ? asked.group() : asked.group(2), "")) {
                        text(column, name);
                    }
                    column.writeBytes(new byte[] {12, 45, 0, 0, 1, 0, 0, (byte) 253, 0, 0, 0, 0, 0});
                    columns.add(column.toByteArray());
                    text(row, VARIABLES.getOrDefault(asked.group(1), asked.group(1).startsWith("character") || asked.group(1).startsWith("collation") ? "utf8mb4" : "1"));
                } while (asked.find());
                int number = 1;
                mysql(out, number++, new byte[] {(byte) columns.size()});
                for (byte[] column : columns) {
                    mysql(out, number++, column);
                }
                mysql(out, number++, new byte[] {(byte) 254, 0, 0, 2, 0});
                mysql(out, number++, row.toByteArray());
                mysql(out, number, new byte[] {(byte) 254, 0, 0, 2, 0});
            }
        });
    }

    private static void text(ByteArrayOutputStream to, String text) {
        to.write(text.length());
        to.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void mysql(DataOutputStream out, int number, byte[] body) throws IOException {
        out.write(new byte[] {(byte) body.length, (byte) (body.length >> 8), (byte) (body.length >> 16), (byte) number});
        out.write(body);
        out.flush();
    }

    private static byte[] mysql(DataInputStream in) throws IOException {
        int length = in.readUnsignedByte() | in.readUnsignedByte() << 8 | in.readUnsignedByte() << 16;
        in.readByte();
        return in.readNBytes(length);
    }

    /** Redis: the older protocol, a login that is always right, and {@code value} for every key. */
    static Loopback redis(String value) throws IOException {
        return new Loopback((in, out, heard) -> {
            for (String count = line(in); count.startsWith("*"); count = line(in)) {
                StringBuilder command = new StringBuilder();
                for (int left = Integer.parseInt(count.substring(1)); left > 0; left--) {
                    command.append(command.isEmpty() ? "" : " ").append(new String(in.readNBytes(Integer.parseInt(line(in).substring(1))), StandardCharsets.UTF_8));
                    line(in);
                }
                heard.add(command.toString());
                String answer = command.toString().startsWith("HELLO") ? "-ERR unknown command 'HELLO'\r\n"
                        : command.toString().startsWith("GET") ? "$" + value.length() + "\r\n" + value + "\r\n" : "+OK\r\n";
                out.write(answer.getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        });
    }
}
