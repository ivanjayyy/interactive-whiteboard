package com.ijse.gdse73.interactivewhiteboard;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class WhiteboardServer {
    private final int port;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();

    public WhiteboardServer(int port) {
        this.port = port;
    }

    public void start() throws IOException {
        ServerSocket serverSocket = new ServerSocket(port);
        System.out.println("WhiteboardServer listening on port " + port);

        while (true) {
            Socket clientSocket = serverSocket.accept();
            ClientHandler handler = new ClientHandler(this, clientSocket);
            clients.add(handler);
            new Thread(handler).start();
            System.out.println("Accepted connection from " + clientSocket.getRemoteSocketAddress());
        }
    }

    void broadcast(String message, ClientHandler exclude) {
        // send to all clients except exclude
        for (ClientHandler ch : clients) {
            if (ch != exclude) {
                ch.send(message);
            }
        }
        // log
        System.out.println("Broadcast: " + message);
    }

    void remove(ClientHandler handler) {
        clients.remove(handler);
        System.out.println("Removed client: " + handler.getClientInfo());
    }

    public static void main(String[] args) {
        int port = 55555;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        try {
            new WhiteboardServer(port).start();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // inner class
    static class ClientHandler implements Runnable {
        private final WhiteboardServer server;
        private final Socket socket;
        private BufferedReader in;
        private PrintWriter out;
        private String clientInfo = "unknown";

        ClientHandler(WhiteboardServer server, Socket socket) {
            this.server = server;
            this.socket = socket;
        }

        String getClientInfo() {
            return clientInfo + " (" + socket.getRemoteSocketAddress() + ")";
        }

        @Override
        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
                out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);

                String line;
                while ((line = in.readLine()) != null) {
                    // update clientInfo when JOIN arrives
                    if (line.startsWith("JOIN|")) {
                        String[] parts = line.split("\\|", 3);
                        if (parts.length >= 2) {
                            clientInfo = parts[1];
                        }
                        System.out.println("JOIN from " + getClientInfo());
                        server.broadcast(line, this);
                    } else if (line.startsWith("QUIT|")) {
                        System.out.println("QUIT from " + getClientInfo());
                        server.broadcast(line, this);
                        break;
                    } else {
                        // DRAW, CLEAR, or other messages
                        server.broadcast(line, this);
                    }
                }
            } catch (IOException e) {
                System.out.println("Connection error with " + getClientInfo() + ": " + e.getMessage());
            } finally {
                try {
                    socket.close();
                } catch (IOException ignored) {}
                server.remove(this);
            }
        }

        void send(String message) {
            if (out != null) out.println(message);
        }
    }
}
