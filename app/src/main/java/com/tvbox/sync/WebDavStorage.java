package com.tvbox.sync;

import java.io.IOException;
import java.util.UUID;

public class WebDavStorage implements SyncStorage {
    private final SyncHttp http;
    private final String baseUrl;
    private final String spaceId;
    private final String authHeader;
    private volatile String lastError = "";

    public WebDavStorage(SyncHttp http, String baseUrl, String spaceId, String authHeader) {
        this.http = http;
        this.baseUrl = normalizeUrl(baseUrl);
        this.spaceId = (spaceId == null || spaceId.isEmpty()) ? SyncProtocol.DEFAULT_SPACE_ID : spaceId;
        this.authHeader = authHeader;
    }

    public String getLastError() {
        return lastError;
    }

    private static String normalizeUrl(String url) {
        if (url == null) return "";
        String s = url.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private String getSpaceUrl() {
        return baseUrl + "/tvbox/" + spaceId;
    }

    private String getFileUrl(String name) {
        return getSpaceUrl() + "/" + name;
    }

    private void applyAuth(SyncHttpRequest request) {
        if (authHeader != null && !authHeader.isEmpty()) {
            request.headers.put("Authorization", authHeader);
        }
    }

    private boolean mkcol(String dirUrl) throws IOException {
        SyncHttpRequest req = new SyncHttpRequest("MKCOL", dirUrl);
        applyAuth(req);
        SyncHttpResponse res = http.execute(req);
        int code = res.statusCode;
        if (code == 201 || code == 200 || code == 405 || code == 301 || code == 302) {
            return true;
        }
        lastError = "MKCOL " + dirUrl + " -> HTTP " + code;
        return false;
    }

    @Override
    public boolean ensure() throws IOException {
        lastError = "";
        // Ensure baseUrl itself if it has a path (e.g. user specified a backup subdir)
        int schemeEnd = baseUrl.indexOf("://");
        int hostStart = schemeEnd >= 0 ? schemeEnd + 3 : 0;
        int firstSlash = baseUrl.indexOf('/', hostStart);
        if (firstSlash > 0 && firstSlash < baseUrl.length() - 1) {
            String origin = baseUrl.substring(0, firstSlash);
            String rel = baseUrl.substring(firstSlash + 1);
            String[] parts = rel.split("/");
            StringBuilder cur = new StringBuilder(origin);
            for (String part : parts) {
                if (part.isEmpty()) continue;
                cur.append('/').append(part);
                if (!mkcol(cur + "/")) {
                    return false;
                }
            }
        }

        // MKCOL /tvbox/
        if (!mkcol(baseUrl + "/tvbox/")) {
            return false;
        }

        // MKCOL /tvbox/<spaceId>/
        return mkcol(getSpaceUrl() + "/");
    }

    @Override
    public byte[] read(String name) throws IOException {
        SyncHttpRequest request = new SyncHttpRequest("GET", getFileUrl(name));
        applyAuth(request);
        SyncHttpResponse response = http.execute(request);
        if (response.statusCode == 200) {
            return response.body;
        }
        if (response.statusCode == 404) {
            return null;
        }
        throw new IOException("WebDAV read failed with status " + response.statusCode);
    }

    @Override
    public boolean write(String name, byte[] bytes, String etag, boolean create) throws IOException {
        SyncHttpRequest request = new SyncHttpRequest("PUT", getFileUrl(name));
        applyAuth(request);
        request.body = bytes;
        if (create) {
            request.headers.put("If-None-Match", "*");
        } else if (etag != null && !etag.isEmpty()) {
            request.headers.put("If-Match", etag);
        }

        SyncHttpResponse response = http.execute(request);
        if (create && (response.statusCode == 400 || response.statusCode == 412 || response.statusCode == 501)) {
            SyncHttpRequest retry = new SyncHttpRequest("PUT", getFileUrl(name));
            applyAuth(retry);
            retry.body = bytes;
            response = http.execute(retry);
        }
        if (response.statusCode >= 200 && response.statusCode < 300) {
            return true;
        }
        lastError = "PUT " + getFileUrl(name) + " -> HTTP " + response.statusCode;
        return false;
    }

    @Override
    public String etag(String name) throws IOException {
        SyncHttpRequest request = new SyncHttpRequest("HEAD", getFileUrl(name));
        applyAuth(request);
        SyncHttpResponse response = http.execute(request);
        if (response.statusCode == 200) {
            String etag = response.getHeader("ETag");
            if (etag != null) return etag;
            return response.getHeader("OC-ETag");
        }
        return null;
    }

    @Override
    public boolean copy(String src, String dst) throws IOException {
        SyncHttpRequest request = new SyncHttpRequest("COPY", getFileUrl(src));
        applyAuth(request);
        request.headers.put("Destination", getFileUrl(dst));
        request.headers.put("Overwrite", "T");
        SyncHttpResponse response = http.execute(request);
        return response.statusCode >= 200 && response.statusCode < 300;
    }

    @Override
    public boolean move(String src, String dst) throws IOException {
        SyncHttpRequest request = new SyncHttpRequest("MOVE", getFileUrl(src));
        applyAuth(request);
        request.headers.put("Destination", getFileUrl(dst));
        request.headers.put("Overwrite", "T");
        SyncHttpResponse response = http.execute(request);
        return response.statusCode >= 200 && response.statusCode < 300;
    }

    @Override
    public boolean delete(String name) throws IOException {
        SyncHttpRequest request = new SyncHttpRequest("DELETE", getFileUrl(name));
        applyAuth(request);
        SyncHttpResponse response = http.execute(request);
        return response.statusCode >= 200 && response.statusCode < 300 || response.statusCode == 404;
    }

    @Override
    public boolean probe() throws IOException {
        if (!ensure()) return false;
        String probeName = ".probe-" + UUID.randomUUID().toString();
        byte[] data = "probe".getBytes("UTF-8");
        boolean writeOk = write(probeName, data, null, true);
        if (writeOk) {
            delete(probeName);
            return true;
        }
        return false;
    }
}
