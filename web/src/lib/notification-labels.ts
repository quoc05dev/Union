const LABELS: Record<string, string> = {
  NEW_MATCH: "💘 Bạn có match mới!",
  NEW_MESSAGE: "💬 Bạn có tin nhắn mới",
  CRUSH_RECEIVED: "👀 Hôm nay có người tại UNETI đang crush bạn",
  CRUSH_MATCHED: "🎉 Crush của bạn cũng thích bạn!",
  PHOTO_REVEALED: "🔓 Ảnh hồ sơ đã được mở khóa",
  POST_COMMENT: "🗨️ Bài viết của bạn có bình luận mới",
  ITS_ME: "🙋 Có người nhận ra bạn trong bài Missed Connection",
};

export function labelOf(type: string) {
  return LABELS[type] ?? type;
}
