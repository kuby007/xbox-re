package com.fongmi.android.tv.cache;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * 下载用 HTTP 抽象（纯接口）。app 内实现走既有 OkHttp 栈（CacheEngine.OkHttpImpl）；
 * JVM 冒烟测试用 HttpURLConnection 实现，下载器逻辑两边共用同一份。
 * 每个请求带 tag（任务身份）：暂停时 cancelTagged(tag) 取消该任务全部在途连接，
 * 让暂停近即时生效，不必等当前数据块读完（CancelFlag 的块边界检查仍保留兜底）。
 */
public interface CacheHttp {

    byte[] getBytes(String url, Map<String, String> headers, Object tag) throws IOException;

    String getText(String url, Map<String, String> headers, Object tag) throws IOException;

    /** 打开响应流；rangeFrom>0 时带 Range 头。调用方负责关闭 body。 */
    StreamResponse open(String url, Map<String, String> headers, long rangeFrom, Object tag) throws IOException;

    /** 取消指定 tag 的全部在途请求；tag 为 null 时取消全部在途请求。已下数据（分片/.part）不受影响。 */
    void cancelTagged(Object tag);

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
