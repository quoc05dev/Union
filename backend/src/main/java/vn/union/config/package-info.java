/**
 * Cấu hình hạ tầng thuần, KHÔNG import module nghiệp vụ nào (tránh phụ thuộc vòng):
 * CORS, Redis, Async, ForwardedHeader, Jackson.
 * Cấu hình gắn với nghiệp vụ đặt trong gói internal của module tương ứng:
 * SecurityConfig -> vn.union.auth.internal, WebSocketConfig -> vn.union.chat.internal,
 * R2Config -> vn.union.media.internal.
 */
package vn.union.config;
