package com.familyos.photo.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.common.web.PageResponse;
import com.familyos.photo.dto.AttachToDiaryRequest;
import com.familyos.photo.dto.CompleteRequest;
import com.familyos.photo.dto.ImportInboxResponse;
import com.familyos.photo.dto.InboxFileResponse;
import com.familyos.photo.dto.PhotoResponse;
import com.familyos.photo.dto.PresignRequest;
import com.familyos.photo.dto.PresignResponse;
import com.familyos.photo.dto.UpdateTakenAtRequest;
import com.familyos.photo.service.PhotoImportService;
import com.familyos.photo.service.PhotoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/photos")
public class PhotoController {

    private final PhotoService photoService;
    private final PhotoImportService photoImportService;

    public PhotoController(PhotoService photoService, PhotoImportService photoImportService) {
        this.photoService = photoService;
        this.photoImportService = photoImportService;
    }

    /** SD카드 백필(architecture/64) — 서버 로컬 inbox 폴더를 스캔해 독립 사진으로 일괄 등록. */
    @PostMapping("/import-inbox")
    public ApiResponse<ImportInboxResponse> importInbox() {
        return ApiResponse.ok(photoImportService.importInbox());
    }

    /** 가져오기 전 미리보기 — 아직 등록 안 된 inbox 파일 목록. */
    @GetMapping("/inbox")
    public ApiResponse<List<InboxFileResponse>> inboxFiles() {
        return ApiResponse.ok(photoImportService.listInboxFiles());
    }

    /** inbox 미리보기 썸네일 — 서명 URL raw 서빙(permitAll, capability URL). */
    @GetMapping("/inbox/raw")
    public ResponseEntity<byte[]> inboxRaw(@RequestParam String filename,
                                           @RequestParam long exp,
                                           @RequestParam String sig) {
        PhotoImportService.RawInboxFile raw = photoImportService.loadInboxRaw(filename, exp, sig);
        MediaType mediaType = raw.mimeType() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(raw.mimeType());
        return ResponseEntity.ok().contentType(mediaType).body(raw.content());
    }

    /** 등록하지 않을 파일을 가져오기 전에 inbox에서 바로 삭제(DB 행 생성 없음). */
    @DeleteMapping("/inbox")
    @ResponseStatus(HttpStatus.OK)
    public ApiResponse<Void> deleteInboxFile(@RequestParam String filename) {
        photoImportService.deleteInboxFile(filename);
        return ApiResponse.ok();
    }

    /** "미정리 사진" 화면 — 내가 올렸고 기록·이벤트 어디에도 안 속한 사진. */
    @GetMapping("/unsorted")
    public ApiResponse<PageResponse<PhotoResponse>> unsorted(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(photoService.listUnsorted(page, size));
    }

    /** 1단계: 업로드 의도 등록(+중복 제거). */
    @PostMapping("/presign")
    public ApiResponse<PresignResponse> presign(@Valid @RequestBody PresignRequest request) {
        return ApiResponse.ok(photoService.presign(request));
    }

    /** 2단계: 바이너리 업로드(서버 경유). presign 응답의 uploadUrl 로 PUT. */
    @PutMapping(value = "/{id}/binary", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ApiResponse<Void> uploadBinary(@PathVariable Long id, @RequestBody byte[] content) {
        photoService.uploadBinary(id, content);
        return ApiResponse.ok();
    }

    /** 3단계: 업로드 확정 + 메타(width/height). */
    @PostMapping("/{id}/complete")
    public ApiResponse<PhotoResponse> complete(@PathVariable Long id, @Valid @RequestBody CompleteRequest request) {
        return ApiResponse.ok(photoService.complete(id, request));
    }

    /** 메타 + 서명 조회 URL 반환(인증 + visibility 판정). */
    @GetMapping("/{id}")
    public ApiResponse<PhotoResponse> get(@PathVariable Long id) {
        return ApiResponse.ok(photoService.getWithSignedUrl(id));
    }

    /** 서명 URL raw 서빙 — exp/sig 만 검증(permitAll, capability URL). */
    @GetMapping("/{id}/raw")
    public ResponseEntity<byte[]> raw(@PathVariable Long id,
                                      @RequestParam long exp,
                                      @RequestParam String sig) {
        PhotoService.RawPhoto raw = photoService.serveRaw(id, exp, sig);
        MediaType mediaType = raw.mimeType() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(raw.mimeType());
        return ResponseEntity.ok().contentType(mediaType).body(raw.content());
    }

    /** 다른 곳(같은 이벤트 등)의 기존 사진을 이 일기에도 첨부(architecture/60 P2) — 원본 열람권한
     * + 대상 일기 편집권한 둘 다 필요, 중복 첨부는 멱등. */
    @PostMapping("/{id}/attach-to-diary")
    public ApiResponse<PhotoResponse> attachToDiary(@PathVariable Long id, @Valid @RequestBody AttachToDiaryRequest request) {
        return ApiResponse.ok(photoService.attachToDiary(id, request));
    }

    /** 촬영일 수동 수정(architecture/55 P4) — 본인 소유만, 위반은 404. */
    @PatchMapping("/{id}")
    public ApiResponse<PhotoResponse> updateTakenAt(@PathVariable Long id, @Valid @RequestBody UpdateTakenAtRequest request) {
        return ApiResponse.ok(photoService.updateTakenAt(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.OK)
    public ApiResponse<Void> delete(@PathVariable Long id) {
        photoService.delete(id);
        return ApiResponse.ok();
    }
}
