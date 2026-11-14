package com.nice.mm.runtime;

import com.nice.mm.runtime.host.forward.ForwardDownloads;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.nice.mm.runtime.ForwardChecks.*;

/** Real HttpURLConnection against loopback server; no Internet or Android networking acceptance. */
public final class ForwardDownloadsChecks {
    public static void main(String[] args)throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var serverThreads=Executors.newFixedThreadPool(2);server.setExecutor(serverThreads);
        var reads=new CountDownLatch(2);var release=new CountDownLatch(1);
        server.createContext("/held",exchange->{
            try{exchange.sendResponseHeaders(200,4);exchange.getResponseBody().write(1);exchange.getResponseBody().flush();reads.countDown();
                try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
                exchange.getResponseBody().write(new byte[]{2,3,4});}finally{exchange.close();}});
        server.createContext("/ok",exchange->{try{exchange.sendResponseHeaders(200,4);exchange.getResponseBody().write(new byte[]{1,2,3,4});}finally{exchange.close();}});
        server.createContext("/redirect",exchange->{exchange.getResponseHeaders().add("Location","/ok");exchange.sendResponseHeaders(302,-1);exchange.close();});
        server.start();var workers=Executors.newFixedThreadPool(2);
        try(var s=new Session(false)) {
            s.enable();s.healthy();var downloads=new ForwardDownloads(s.host);s.context.own(downloads);
            String base="http://127.0.0.1:"+server.getAddress().getPort();var canceled=new AtomicBoolean();
            var first=Files.createTempFile("nice-http-", ".part");var second=Files.createTempFile("nice-http-", ".part");
            try {
                var a=workers.submit(()->downloads.copy(base+"/held",first.toFile(),16,canceled));
                var b=workers.submit(()->downloads.copy(base+"/held",second.toFile(),16,new AtomicBoolean()));
                check(reads.await(2,TimeUnit.SECONDS),"Two real HTTP requests concurrently admitted");
                try{downloads.copy(base+"/ok",first.toFile(),16,new AtomicBoolean());throw new AssertionError("Third request must refuse");}
                catch(RejectedExecutionException expected){}
                canceled.set(true);downloads.cancel(canceled);release.countDown();
                check(!a.get(3,TimeUnit.SECONDS)&&b.get(3,TimeUnit.SECONDS),"Cancel only its connection, unrelated request completes");
                check(downloads.copy(base+"/redirect",first.toFile(),16,new AtomicBoolean()),"Finite redirect and permit reuse");
                check(!downloads.copy(base+"/ok",first.toFile(),3,new AtomicBoolean()),"Content length cannot exceed byte cap");
                check(!downloads.copy(base+"/ok",first.toFile(),16,canceled),"Pre-canceled request does not start");
                downloads.close();check(!downloads.copy(base+"/ok",first.toFile(),16,new AtomicBoolean()),"Closed downloader refuses request");
            }finally{release.countDown();Files.deleteIfExists(first);Files.deleteIfExists(second);}
            s.errors.clear();
        }finally{release.countDown();workers.shutdownNow();server.stop(0);serverThreads.shutdownNow();}
        System.out.println("PASS real loopback HTTP: two requests/third refusal, token-specific cancel, survivor, redirect, bytes, pre-cancel/closed and permit reuse; Android networking remains untested");
    }
}