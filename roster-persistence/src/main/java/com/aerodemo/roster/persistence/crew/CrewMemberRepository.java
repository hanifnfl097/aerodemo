package com.aerodemo.roster.persistence.crew;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CrewMemberRepository
    extends JpaRepository<CrewMember, UUID>, JpaSpecificationExecutor<CrewMember> {

  Optional<CrewMember> findByEmployeeNo(String employeeNo);
}
