package com.example.fintrack.app.core.network;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

/**
 * Lớp giả lập dữ liệu mạng (Mock Interceptor) dùng trong quá trình kiểm thử (Testing) hoặc khi Backend chưa hoàn thiện.
 * Nó sẽ "chặn" các request gửi đi và tự động trả về dữ liệu JSON mẫu lập tức mà không cần gọi đến Server thật.
 */
public class MockInterceptor implements Interceptor {

    // Định nghĩa kiểu dữ liệu trả về là JSON
    private static final MediaType MEDIA_TYPE_JSON = MediaType.parse("application/json");
    private final Gson gson = new Gson();
    private JsonObject mockNotificationSettings;

    private synchronized JsonObject notificationSettings() {
        if (mockNotificationSettings == null) {
            mockNotificationSettings = gson.fromJson("{"
                    + "\"notificationsEnabled\":true,"
                    + "\"dailyReminderEnabled\":true,"
                    + "\"dailyReminderTime\":\"20:00:00\","
                    + "\"budgetAlertEnabled\":true,"
                    + "\"budgetAlertThresholdPercent\":80,"
                    + "\"budgetExceedAlertEnabled\":true,"
                    + "\"otherNotificationsEnabled\":true,"
                    + "\"emailFinanceEnabled\":false,"
                    + "\"updatedAt\":\"2026-12-01T00:00:00Z\""
                    + "}", JsonObject.class);
        }
        return mockNotificationSettings;
    }

    private synchronized String handleNotificationSettings(Request request) {
        JsonObject current = notificationSettings();
        if ("PATCH".equalsIgnoreCase(request.method()) && request.body() != null) {
            try {
                Buffer buffer = new Buffer();
                request.body().writeTo(buffer);
                JsonObject patch = gson.fromJson(buffer.readString(StandardCharsets.UTF_8), JsonObject.class);
                if (patch != null) {
                    for (String key : patch.keySet()) {
                        if (!patch.get(key).isJsonNull()) {
                            current.add(key, patch.get(key));
                        }
                    }
                }
            } catch (Exception ignored) { }
        }
        JsonObject envelope = new JsonObject();
        envelope.addProperty("success", true);
        envelope.addProperty("message", "Notification settings");
        envelope.add("data", current);
        envelope.addProperty("code", 200);
        return gson.toJson(envelope);
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        // Lấy đường dẫn (path) của API đang được gọi (ví dụ: "/login", "/register"...)
        String path = chain.request().url().encodedPath();

        // Giả lập độ trễ mạng (chờ 400 mili-giây) để giống như đang gọi mạng thật
        try {
            Thread.sleep(400);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }

        // shortcut: the mock flavor has no AI; screens show the "AI unavailable" path. Use dev + local compose to try AI.
        if (path.contains("/api/v1/ai/")) {
            return new Response.Builder().code(503).message("Service Unavailable").request(chain.request())
                    .protocol(Protocol.HTTP_1_1).addHeader("content-type", MEDIA_TYPE_JSON.toString())
                    .body(ResponseBody.create("{\"status\":503,\"errorCode\":\"AI_UNAVAILABLE\"}", MEDIA_TYPE_JSON)).build();
        }

        // Lấy đoạn JSON mẫu tương ứng với đường dẫn API
        String jsonResponse = path.endsWith("/users/me/notification-settings")
                ? handleNotificationSettings(chain.request())
                : getMockJsonResponse(path);

        // Tạo và trả về một Response giả lập chứa dữ liệu JSON mẫu với mã thành công 200 (OK)
        int status = statusFor(path);
        ResponseBody body = ResponseBody.create(isEmptySuccess(path) ? "" : jsonResponse, MEDIA_TYPE_JSON);
        return new Response.Builder()
                .code(status)
                .message(status == 204 ? "No Content" : "OK")
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .body(body)
                .addHeader("content-type", MEDIA_TYPE_JSON.toString())
                .build();
    }

    private int statusFor(String path) {
        if (path.endsWith("/register")) return 201;
        if (path.endsWith("/resend-verification") || path.endsWith("/forgot-password")) return 202;
        if (path.endsWith("/verify-email") || path.endsWith("/reset-password") || path.endsWith("/logout")) return 204;
        return 200;
    }

    private boolean isEmptySuccess(String path) {
        return path.endsWith("/register") || path.endsWith("/resend-verification")
                || path.endsWith("/forgot-password") || path.endsWith("/verify-email")
                || path.endsWith("/reset-password") || path.endsWith("/logout");
    }

    /**
     * Hàm phụ trợ quyết định sẽ trả về chuỗi JSON mẫu nào dựa vào đường dẫn API gọi đến
     */
    private String getMockJsonResponse(String path) {
        if (path.endsWith("/login")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Đăng nhập thành công\",\n" +
                    "  \"data\": {\n" +
                    "    \"onboardingCompleted\": true,\n" +
                    "    \"token\": {\n" +
                    "      \"accessToken\": \"mock_access_token_123456789\",\n" +
                    "      \"refreshToken\": \"mock_refresh_token_987654321\",\n" +
                    "      \"tokenType\": \"Bearer\",\n" +
                    "      \"expiresIn\": 900\n" +
                    "    }\n" +
                    "  },\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.endsWith("/register")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Đăng ký thành công. Vui lòng kiểm tra email để nhận mã OTP.\",\n" +
                    "  \"data\": null,\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.endsWith("/verify-email")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Xác thực email thành công!\",\n" +
                    "  \"data\": null,\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.endsWith("/resend-verification")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Mã OTP mới đã được gửi đến email của bạn.\",\n" +
                    "  \"data\": null,\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.endsWith("/forgot-password")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Yêu cầu đặt lại mật khẩu đã được gửi. Vui lòng kiểm tra OTP.\",\n" +
                    "  \"data\": null,\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.endsWith("/reset-password")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Đặt lại mật khẩu thành công!\",\n" +
                    "  \"data\": null,\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.endsWith("/refresh") || path.endsWith("/change-password")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Authentication successful\",\n" +
                    "  \"data\": {\n" +
                    "    \"accessToken\": \"mock_access_token_123456789\",\n" +
                    "    \"refreshToken\": \"mock_refresh_token_987654321\",\n" +
                    "    \"tokenType\": \"Bearer\",\n" +
                    "    \"expiresIn\": 900\n" +
                    "  },\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.endsWith("/users/me/first-setup")) {
            return "{\"success\": true, \"message\": \"First setup completed\", "
                    + "\"data\": {\"onboardingCompleted\": true}, \"code\": 200}";
        } else if (path.endsWith("/users/me")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Lấy thông tin thành công\",\n" +
                    "  \"data\": {\n" +
                    "    \"id\": \"user_demo_001\",\n" +
                    "    \"username\": \"demo\",\n" +
                    "    \"email\": \"demo@fintrack.com\",\n" +
                    "    \"displayName\": \"Nguyễn Văn Demo\"\n" +
                    "  },\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.contains("/wallets")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Lấy danh sách ví thành công\",\n" +
                    "  \"data\": [\n" +
                    "    {\n" +
                    "      \"id\": \"wallet_01\",\n" +
                    "      \"name\": \"Ví chính\",\n" +
                    "      \"balance\": 15000000.0,\n" +
                    "      \"currency\": \"VND\"\n" +
                    "    },\n" +
                    "    {\n" +
                    "      \"id\": \"wallet_02\",\n" +
                    "      \"name\": \"Tiết kiệm\",\n" +
                    "      \"balance\": 50000000.0,\n" +
                    "      \"currency\": \"VND\"\n" +
                    "    }\n" +
                    "  ],\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.contains("/categories")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Lấy danh mục thành công\",\n" +
                    "  \"data\": [\n" +
                    "    { \"id\": \"cat_01\", \"name\": \"Ăn uống\", \"type\": \"EXPENSE\", \"icon\": \"ic_food\" },\n" +
                    "    { \"id\": \"cat_02\", \"name\": \"Lương\", \"type\": \"INCOME\", \"icon\": \"ic_salary\" },\n" +
                    "    { \"id\": \"cat_03\", \"name\": \"Di chuyển\", \"type\": \"EXPENSE\", \"icon\": \"ic_transport\" }\n" +
                    "  ],\n" +
                    "  \"code\": 200\n" +
                    "}";
        } else if (path.contains("/transactions")) {
            return "{\n" +
                    "  \"success\": true,\n" +
                    "  \"message\": \"Lấy danh sách giao dịch thành công\",\n" +
                    "  \"data\": [\n" +
                    "    {\n" +
                    "      \"id\": \"txn_01\",\n" +
                    "      \"title\": \"Ăn trưa\",\n" +
                    "      \"amount\": 50000.0,\n" +
                    "      \"type\": \"EXPENSE\",\n" +
                    "      \"date\": \"2026-10-28\",\n" +
                    "      \"category\": \"Ăn uống\",\n" +
                    "      \"wallet\": \"Ví chính\"\n" +
                    "    },\n" +
                    "    {\n" +
                    "      \"id\": \"txn_02\",\n" +
                    "      \"title\": \"Nhận lương tháng 10\",\n" +
                    "      \"amount\": 15000000.0,\n" +
                    "      \"type\": \"INCOME\",\n" +
                    "      \"date\": \"2026-10-27\",\n" +
                    "      \"category\": \"Lương\",\n" +
                    "      \"wallet\": \"Ví chính\"\n" +
                    "    }\n" +
                    "  ],\n" +
                    "  \"code\": 200\n" +
                    "}";
        }

        // Phản hồi mẫu mặc định cho các API khác chưa được định nghĩa cụ thể
        return "{\n" +
                "  \"success\": true,\n" +
                "  \"message\": \"Thành công (Mock Mode)\",\n" +
                "  \"data\": null,\n" +
                "  \"code\": 200\n" +
                "}";
    }
}
