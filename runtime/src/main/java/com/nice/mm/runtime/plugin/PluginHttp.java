package com.nice.mm.runtime.plugin;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Synchronous worker-only HTTP. Owned cancellation disconnects the live request. */
public final class PluginHttp {
    private final PluginOwner owner;
    private final PluginFiles files;
    PluginHttp(PluginOwner owner,PluginFiles files){this.owner=owner;this.files=files;}
    public Map<String,Object> request(String url,String method,Map<String,String> headers,String body) throws Exception {
        owner.requireWorker();
        if(body!=null && body.getBytes(StandardCharsets.UTF_8).length>1024*1024) throw new IOException("HTTP request capacity");
        return exchange(url,method,headers,body,1024*1024,null);
    }
    public String download(String url,Map<String,String> headers,String relative) throws Exception {
        owner.requireWorker();
        exchange(url,"GET",headers,null,32*1024*1024,relative);
        return files.path(relative);
    }
    private Map<String,Object> exchange(String address,String method,Map<String,String> headers,String body,int max,String file) throws Exception {
        if(address==null || address.length()>4096 || !Set.of("GET","POST","PUT","DELETE").contains(method)
                || headers==null || headers.size()>32) throw new IllegalArgumentException("HTTP arguments");
        URL url=new URL(address);
        if(!Set.of("http","https").contains(url.getProtocol()) || url.getUserInfo()!=null) throw new IOException("HTTP URL scheme");
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        AutoCloseable cancellation=connection::disconnect;
        owner.own(cancellation);
        try (AutoCloseable waiting=bsh.ExecutionBudget.blocking()) {
            connection.setConnectTimeout(10000);connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(false);connection.setRequestMethod(method);
            for(var header:headers.entrySet()) {
                if(header.getKey()==null || header.getValue()==null || header.getKey().length()>128 || header.getValue().length()>8192
                        || header.getKey().matches("(?s).*[\\r\\n].*") || header.getValue().matches("(?s).*[\\r\\n].*"))
                    throw new IOException("HTTP header capacity");
                connection.setRequestProperty(header.getKey(),header.getValue());
            }
            owner.check();
            if(body!=null) {
                connection.setDoOutput(true);
                byte[] data=body.getBytes(StandardCharsets.UTF_8);connection.setFixedLengthStreamingMode(data.length);
                try(OutputStream output=connection.getOutputStream()){output.write(data);}
            }
            int code=connection.getResponseCode();
            long length=connection.getContentLengthLong();
            if(length>max)throw new IOException("HTTP response capacity");
            byte[] response;
            InputStream stream=code>=400?connection.getErrorStream():connection.getInputStream();
            try(InputStream input=stream) {response=input==null?new byte[0]:PluginFiles.limited(input,max);}
            owner.check();
            if(file!=null) {
                if(code<200 || code>=300)throw new IOException("Download HTTP status");
                files.write(file,response);
            }
            return Map.of("status",code,"body",file==null?new String(response,StandardCharsets.UTF_8):"",
                    "contentType",Objects.toString(connection.getContentType(),""));
        } finally {owner.release(cancellation);}
    }
}