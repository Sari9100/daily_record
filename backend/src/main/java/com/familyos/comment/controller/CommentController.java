package com.familyos.comment.controller;

import com.familyos.comment.dto.CommentRequest;
import com.familyos.comment.dto.CommentResponse;
import com.familyos.comment.dto.CommentUpdateRequest;
import com.familyos.comment.dto.MentionableMemberResponse;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.service.CommentService;
import com.familyos.common.web.ApiResponse;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 코멘트(architecture/39, S8). 권한은 대상 정책에 위임({@code CommentAccessPolicy}) — 위반은 404. */
@RestController
@RequestMapping("/api/v1/comments")
public class CommentController {

    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CommentResponse> create(@Valid @RequestBody CommentRequest request) {
        return ApiResponse.ok(commentService.create(request));
    }

    @GetMapping
    public ApiResponse<List<CommentResponse>> list(
            @RequestParam CommentTargetType targetType,
            @RequestParam Long targetId,
            @RequestParam(required = false) @Nullable Long cursor,
            @RequestParam(required = false) @Nullable Integer limit) {
        return ApiResponse.ok(commentService.list(targetType, targetId, cursor, limit));
    }

    @PatchMapping("/{id}")
    public ApiResponse<CommentResponse> update(@PathVariable Long id, @Valid @RequestBody CommentUpdateRequest request) {
        return ApiResponse.ok(commentService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        commentService.delete(id);
        return ApiResponse.ok();
    }

    /** 멘션 가능한 구성원(그 대상을 볼 수 있는 사람만, 본인 제외) — UI는 이 결과만 보여준다. */
    @GetMapping("/mentionable")
    public ApiResponse<List<MentionableMemberResponse>> mentionable(
            @RequestParam CommentTargetType targetType,
            @RequestParam Long targetId) {
        return ApiResponse.ok(commentService.mentionable(targetType, targetId));
    }
}
