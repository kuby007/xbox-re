package com.fongmi.android.tv.cache;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * 下载用 HTTP 抽象（纯接口）。app 内实现走既有 OkHttp 栈（CacheEngine.OkHttpImpl）；
 * JVM 冒烟测试用 HttpURLConnection 实现，下载器逻辑两边共用同一份。
 */
public interface CacheHttp {

    byte[] getBytes(String url, Map<String, String> headers) throws IOException;

    String getText(String url, Map<String, String> headers) throws IOException;

    /** 打开响应流；rangeFrom>0 时带 Range 头。调用方负责关闭 body。 */
    StreamResponse open(String url, Map<String, String> headers, long rangeFrom) throws IOException;

    final class StreamResponse {
        public final int status;
        public final long contentLength;
        public final InputStream body;

        public StreamResponse(int status, long contentLength, InputStream body) {
            this.status = status;
            this.contentLength = contentLength;
            this.body = body;
        }
    }

    interface Progress {
        void onBytes(long deltaBytes) throws IOException;
    }

    interface CancelFlag {
        boolean isCancelled();
    }
}
