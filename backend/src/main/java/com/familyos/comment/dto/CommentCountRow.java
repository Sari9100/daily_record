package com.familyos.comment.dto;

/** 대상 id 묶음에 대한 단일 GROUP BY 결과 행(N+1 금지, architecture/39 K13). */
public record CommentCountRow(Long targetId, Long count) {
}
