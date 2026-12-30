package com.familyos.photo.dto;

import java.util.List;

/** POST /photos/import-inbox 응답 — inbox 폴더 스캔 결과. */
public record ImportInboxResponse(int imported, int duplicates, List<ImportError> errors) {

    public record ImportError(String filename, String reason) {
    }
}
