package com.familyos.ledger.access;

import org.jspecify.annotations.Nullable;

/** 계좌의 용도별 사용 가능 여부. reason 은 화면 표시용 문장(불가일 때만). */
public record AccountUsability(Usable expense, Usable income, Usable transferSource, Usable transferTarget) {

    public record Usable(boolean ok, @Nullable String reason) {
        public static Usable yes() {
            return new Usable(true, null);
        }

        public static Usable no(String reason) {
            return new Usable(false, reason);
        }
    }
}
