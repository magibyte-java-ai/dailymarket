package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.OptionGroup;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OptionGroupRepository extends JpaRepository<OptionGroup, Long> {

    Optional<OptionGroup> findByCode(String code);

    @Query("select distinct g from OptionGroup g left join fetch g.choices order by g.sortOrder, g.id")
    List<OptionGroup> findAllWithChoices();
}
