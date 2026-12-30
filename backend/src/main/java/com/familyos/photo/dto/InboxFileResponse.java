package com.familyos.photo.dto;

/** GET /photos/inbox — 아직 등록 전, inbox 폴더에 있는 파일 미리보기 1건. */
public record InboxFileResponse(String filename, long sizeBytes, boolean supported, String url) {
}
