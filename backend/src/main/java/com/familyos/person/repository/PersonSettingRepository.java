package com.familyos.person.repository;

import com.familyos.person.entity.PersonSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PersonSettingRepository extends JpaRepository<PersonSetting, Long> {

    Optional<PersonSetting> findByPersonId(Long personId);

    /** R3(자녀 자동 열람 설정) 일괄 조회, 구성원 색 resolver 입력으로도 쓰인다. */
    List<PersonSetting> findByPersonIdIn(Collection<Long> personIds);
}
