package com.sjb.patterntranslator;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class OpenAIClient {
    private OpenAIClient() {}

    public interface Callback {
        void onSuccess(JSONObject result);
        void onError(String message);
    }

    public static void translate(
            String apiKey,
            String model,
            String systemPrompt,
            String text,
            byte[] imageJpeg,
            Callback callback
    ) {
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://api.openai.com/v1/responses");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(30000);
                conn.setReadTimeout(90000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
                conn.setRequestProperty("Content-Type", "application/json");

                JSONObject body = new JSONObject();
                body.put("model", model == null || model.isBlank() ? "gpt-6.1-terra" : model.trim());
                body.put("instructions", systemPrompt);

                JSONArray content = new JSONArray();
                JSONObject textPart = new JSONObject();
                textPart.put("type", "input_text");
                textPart.put("text", (text == null || text.isBlank())
                        ? "첨부된 이미지의 대화/문구를 읽고 의미를 파악한 뒤 자연스럽게 번역해줘."
                        : text);
                content.put(textPart);

                if (imageJpeg != null && imageJpeg.length > 0) {
                    JSONObject imagePart = new JSONObject();
                    imagePart.put("type", "input_image");
                    imagePart.put("image_url", "data:image/jpeg;base64," +
                            Base64.encodeToString(imageJpeg, Base64.NO_WRAP));
                    content.put(imagePart);
                }

                JSONObject user = new JSONObject();
                user.put("role", "user");
                user.put("content", content);
                JSONArray input = new JSONArray();
                input.put(user);
                body.put("input", input);

                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                }

                int code = conn.getResponseCode();
                InputStream stream = code >= 200 && code < 300
                        ? conn.getInputStream() : conn.getErrorStream();
                String response = readAll(stream);

                if (code < 200 || code >= 300) {
                    String msg = "API 오류 (" + code + ")";
                    try {
                        JSONObject e = new JSONObject(response);
                        msg += ": " + e.optJSONObject("error").optString("message", response);
                    } catch (Exception ignore) {
                        msg += ": " + response;
                    }
                    callback.onError(msg);
                    return;
                }

                JSONObject root = new JSONObject(response);
                String outputText = extractOutputText(root);
                if (outputText == null || outputText.isBlank()) {
                    callback.onError("번역 결과를 읽지 못했습니다.");
                    return;
                }
                outputText = outputText.trim();
                if (outputText.startsWith("```")) {
                    outputText = outputText.replaceFirst("^\\s*```(?:json)?\\s*", "")
                            .replaceFirst("\\s*```\\s*$", "").trim();
                }
                callback.onSuccess(new JSONObject(outputText));
            } catch (Exception e) {
                callback.onError(e.getMessage() == null ? e.toString() : e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private static String extractOutputText(JSONObject root) {
        JSONArray output = root.optJSONArray("output");
        if (output == null) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < output.length(); i++) {
            JSONObject item = output.optJSONObject(i);
            if (item == null) continue;
            JSONArray content = item.optJSONArray("content");
            if (content == null) continue;
            for (int j = 0; j < content.length(); j++) {
                JSONObject c = content.optJSONObject(j);
                if (c == null) continue;
                if ("output_text".equals(c.optString("type"))) {
                    sb.append(c.optString("text"));
                }
            }
        }
        return sb.toString();
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }
}
