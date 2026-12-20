package com.familyos.person.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.person.dto.ChangeMemberColorRequest;
import com.familyos.person.dto.PersonSettingResponse;
import com.familyos.person.dto.UpdateNotificationSettingRequest;
import com.familyos.person.dto.UpdatePersonSettingRequest;
import com.familyos.person.service.PersonSettingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 개인 설정 API. 본인(FamilyContext.personId) 기준. */
@RestController
@RequestMapping("/api/v1/me/settings")
public class MeSettingsController {

    private final PersonSettingService settingService;

    public MeSettingsController(PersonSettingService settingService) {
        this.settingService = settingService;
    }

    @GetMapping
    public ApiResponse<PersonSettingResponse> getSettings() {
        return ApiResponse.ok(settingService.getMySettings());
    }

    @PutMapping
    public ApiResponse<PersonSettingResponse> updateSettings(
            @Valid @RequestBody UpdatePersonSettingRequest request) {
        return ApiResponse.ok(settingService.updateMySettings(
                request.sharedScheduleDetailLevel(),
                request.ledgerDefaultView(),
                request.scheduleDefaultView(),
                request.diaryDefaultView(),
                request.shareLedgerWithParents(),
                request.statsDefaultBasis()));
    }

    /** 구성원 색 변경(S2). color=null 이면 기본 배정으로 되돌린다. */
    @PutMapping("/member-color")
    public ApiResponse<PersonSettingResponse> changeMemberColor(
            @Valid @RequestBody ChangeMemberColorRequest request) {
        return ApiResponse.ok(settingService.changeMemberColor(request.color()));
    }

    /** [S5 N13] 알림 수신 설정 — 기존 PUT /me/settings 와 별도(null 의미가 겹쳐서 분리). */
    @PutMapping("/notifications")
    public ApiResponse<PersonSettingResponse> updateNotificationSettings(
            @Valid @RequestBody UpdateNotificationSettingRequest request) {
        return ApiResponse.ok(settingService.updateNotificationSettings(
                request.notifySharedSpend(), request.notifyMinAmount(), request.notifyComments(),
                request.notifyDailyBrief()));
    }
}
