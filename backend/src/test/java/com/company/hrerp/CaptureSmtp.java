package com.company.hrerp;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Actual loopback SMTP fixture. It never forwards a message to another server. */
final class CaptureSmtp implements AutoCloseable {
    private final ServerSocket server;final List<String> messages=new CopyOnWriteArrayList<>();volatile boolean rejectData;volatile java.util.concurrent.CountDownLatch dataEntered,holdData;
    CaptureSmtp(){try{server=new ServerSocket(0,50,InetAddress.getByName("127.0.0.1"));Thread.ofPlatform().daemon(true).start(()->{while(!server.isClosed())try{Socket socket=server.accept();Thread.ofVirtual().start(()->handle(socket));}catch(IOException ignored){}});}catch(IOException e){throw new IllegalStateException(e);}}
    int port(){return server.getLocalPort();}
    private void handle(Socket socket){try(socket;var reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));var writer=new PrintWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8),true)){
        socket.setSoTimeout(10000);writer.print("220 localhost test SMTP\r\n");writer.flush();String line;while((line=reader.readLine())!=null){String command=line.toUpperCase(Locale.ROOT);
            if(command.startsWith("EHLO")||command.startsWith("HELO"))writer.print("250 localhost\r\n");
            else if(command.startsWith("MAIL FROM:")||command.startsWith("RCPT TO:")||command.startsWith("RSET")||command.startsWith("NOOP"))writer.print("250 OK\r\n");
            else if(command.equals("DATA")){writer.print("354 End with dot\r\n");writer.flush();var data=new StringBuilder();while((line=reader.readLine())!=null&&!line.equals("."))data.append(line.startsWith("..")?line.substring(1):line).append("\r\n");if(dataEntered!=null)dataEntered.countDown();if(holdData!=null)try{holdData.await(5,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}if(rejectData)writer.print("451 temporary test failure\r\n");else{messages.add(data.toString());writer.print("250 accepted by local test sink\r\n");}}
            else if(command.equals("QUIT")){writer.print("221 bye\r\n");writer.flush();break;}else writer.print("500 unsupported test command\r\n");writer.flush();
        }
    }catch(IOException ignored){}}
    @Override public void close(){try{server.close();}catch(IOException ignored){}}
}
