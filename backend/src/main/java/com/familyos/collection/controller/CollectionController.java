package com.familyos.collection.controller;

import com.familyos.collection.dto.CollectionCandidatesResponse;
import com.familyos.collection.dto.CollectionCoverRequest;
import com.familyos.collection.dto.CollectionItemsRequest;
import com.familyos.collection.dto.CollectionItemsResponse;
import com.familyos.collection.dto.CollectionRequest;
import com.familyos.collection.dto.CollectionResponse;
import com.familyos.collection.dto.CollectionSummaryResponse;
import com.familyos.collection.service.CollectionItemService;
import com.familyos.collection.service.CollectionService;
import com.familyos.common.web.ApiResponse;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/collections")
public class CollectionController {

    private final CollectionService collectionService;
    private final CollectionItemService collectionItemService;

    public CollectionController(CollectionService collectionService, CollectionItemService collectionItemService) {
        this.collectionService = collectionService;
        this.collectionItemService = collectionItemService;
    }

    @GetMapping
    public ApiResponse<List<CollectionResponse>> list(
            @RequestParam(required = false) @Nullable String status,
            @RequestParam(required = false) @Nullable Integer year,
            @RequestParam(required = false) @Nullable Long tagId,
            @RequestParam(required = false) @Nullable Long memberId) {
        return ApiResponse.ok(collectionService.list(status, year, tagId, memberId));
    }

    /** [R-b §2.4] 가져오기 후보. 리터럴 경로이므로 {@code /{id}} 보다 먼저 매칭된다. */
    @GetMapping("/candidates")
    public ApiResponse<CollectionCandidatesResponse> candidates(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(collectionItemService.candidates(from, to));
    }

    /** 묶음 요약 — 연결된 거래·일정·기록·사진 집계. */
    @GetMapping("/{id}/summary")
    public ApiResponse<CollectionSummaryResponse> summary(@PathVariable Long id) {
        return ApiResponse.ok(collectionService.summary(id));
    }

    /** [R-b §2.3] 단건 — 참여자·게스트·상태·집계 포함. */
    @GetMapping("/{id}")
    public ApiResponse<CollectionResponse> get(@PathVariable Long id) {
        return ApiResponse.ok(collectionService.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CollectionResponse> create(@Valid @RequestBody CollectionRequest request) {
        return ApiResponse.ok(collectionService.create(request));
    }

    /** [R-b §2.5] 가져오기 후보를 이 이벤트에 일괄 연결. 하나라도 실패하면 전체 롤백. */
    @PostMapping("/{id}/items")
    public ApiResponse<CollectionItemsResponse> addItems(@PathVariable Long id,
                                                         @Valid @RequestBody CollectionItemsRequest request) {
        return ApiResponse.ok(collectionItemService.linkItems(id,
                request.transactionIds(), request.diaryIds(), request.photoIds()));
    }

    @PutMapping("/{id}")
    public ApiResponse<CollectionResponse> update(@PathVariable Long id,
                                                  @Valid @RequestBody CollectionRequest request) {
        return ApiResponse.ok(collectionService.update(id, request));
    }

    /** [UX-D C1] 대표 사진 지정/해제 — 전체 수정 PUT과 별도 엔드포인트(실수로 지워지지 않게). */
    @PutMapping("/{id}/cover")
    public ApiResponse<CollectionResponse> setCover(@PathVariable Long id,
                                                     @Valid @RequestBody CollectionCoverRequest request) {
        return ApiResponse.ok(collectionService.setCover(id, request.photoId()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        collectionService.delete(id);
        return ApiResponse.ok();
    }
}
