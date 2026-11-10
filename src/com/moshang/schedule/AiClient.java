package com.moshang.schedule;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/** 最小 OpenAI 兼容客户端（纯 HttpURLConnection，无第三方库），支持文字 + 图片混合输入 */
public class AiClient {

    public static class Msg {
        public final String role;
        public final String content;
        /** data URL（data:image/jpeg;base64,...），null 表示纯文字 */
        public final String image;

        public Msg(String role, String content) {
            this(role, content, null);
        }

        public Msg(String role, String content, String image) {
            this.role = role;
            this.content = content == null ? "" : content;
            this.image = image;
        }

        public boolean hasImage() {
            return image != null && image.length() > 0;
        }
    }

    /** 模型不接受图片输入。带上模型名，好让界面直接告诉用户换哪个 */
    public static class NoVisionException extends Exception {
        public final String model;

        public NoVisionException(String model, String detail) {
            super(detail);
            this.model = model;
        }
    }

    /** 同步调用，必须在子线程执行 */
    public static String chat(AiConfig cfg, String system, List<Msg> history) throws Exception {
        boolean withImage = false;
        for (Msg m : history) {
            if (m.hasImage()) {
                withImage = true;
                break;
            }
        }

        JSONObject body = new JSONObject();
        body.put("model", cfg.model);
        body.put("temperature", 0.2);
        body.put("stream", false);

        JSONArray msgs = new JSONArray();
        if (system != null && system.length() > 0) {
            msgs.put(new JSONObject().put("role", "system").put("content", system));
        }
        for (Msg m : history) {
            msgs.put(toJson(m));
        }
        body.put("messages", msgs);

        byte[] payload = body.toString().getBytes("UTF-8");
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(cfg.endpoint()).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            // 带图时图片要上传 + 模型要多花时间看图，读超时放宽
            conn.setReadTimeout(withImage ? 120000 : 90000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Authorization", "Bearer " + cfg.key.trim());

            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = readAll(is);
            if (code >= 400) {
                String brief = brief(text);
                if (withImage && rejectsImage(code, text)) {
                    throw new NoVisionException(cfg.model, brief);
                }
                throw new Exception("HTTP " + code + "：" + brief);
            }
            JSONObject o = new JSONObject(text);
            JSONArray choices = o.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                throw new Exception("返回里没有 choices：" + brief(text));
            }
            JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
            if (msg == null) throw new Exception("返回结构不认识：" + brief(text));
            String content = msg.optString("content", "");
            if (content.length() == 0) {
                // 个别推理模型把结果放在 reasoning_content
                content = msg.optString("reasoning_content", "");
            }
            if (content.length() == 0) throw new Exception("模型返回了空内容");
            return content;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 纯文字时 content 用字符串（兼容性最好）；带图才用多模态数组 */
    private static JSONObject toJson(Msg m) throws Exception {
        JSONObject o = new JSONObject();
        o.put("role", m.role);
        if (!m.hasImage()) {
            o.put("content", m.content);
            return o;
        }
        JSONArray parts = new JSONArray();
        String txt = m.content.trim();
        if (txt.length() > 0) {
            parts.put(new JSONObject().put("type", "text").put("text", txt));
        }
        parts.put(new JSONObject()
                .put("type", "image_url")
                .put("image_url", new JSONObject().put("url", m.image)));
        o.put("content", parts);
        return o;
    }

    /**
     * 判断这次失败是不是"模型不吃图片"造成的。
     * 鉴权 / 额度 / 模型不存在 / 限流 与图片无关，先排除掉；
     * 剩下的 4xx 在带图场景里几乎只有一个成因：请求体里的图片部分不被接受。
     */
    private static boolean rejectsImage(int code, String text) {
        if (code == 401 || code == 403 || code == 404 || code == 429) return false;
        String t = text == null ? "" : text.toLowerCase();
        // 有些网关把"密钥错""模型不存在""余额不足"也塞进 400，这些跟图片无关
        String[] other = {
                "api key", "api_key", "apikey", "quota", "balance", "insufficient",
                "rate limit", "model not found", "no such model", "invalid model",
                "模型不存在", "余额", "额度", "未授权"
        };
        for (String k : other) {
            if (t.contains(k)) return false;
        }
        if (code >= 500) {
            // 服务端炸了不一定赖图片，除非错误里明确提到
            return t.contains("image") || t.contains("vision")
                    || t.contains("multimodal") || t.contains("图片")
                    || t.contains("图像") || t.contains("多模态");
        }
        return code >= 400;
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static String brief(String s) {
        if (s == null) return "";
        s = s.replace("\n", " ").trim();
        return s.length() > 220 ? s.substring(0, 220) + "…" : s;
    }
}
