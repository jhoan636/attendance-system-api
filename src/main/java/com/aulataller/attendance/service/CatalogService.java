package com.aulataller.attendance.service;

import com.aulataller.attendance.dto.common.IdNameDto;
import com.aulataller.attendance.entity.CatalogItem;
import com.aulataller.attendance.repository.AcademicProgramRepository;
import com.aulataller.attendance.repository.AccompanimentCourseRepository;
import com.aulataller.attendance.repository.CampusRepository;
import com.aulataller.attendance.repository.ServiceTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Catálogos activos, ordenados por nombre. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogService {

    private final CampusRepository campusRepository;
    private final AcademicProgramRepository academicProgramRepository;
    private final ServiceTypeRepository serviceTypeRepository;
    private final AccompanimentCourseRepository accompanimentCourseRepository;

    public List<IdNameDto> getActiveCampuses() {
        return toDtos(campusRepository.findByActiveTrueOrderByNameAsc());
    }

    public List<IdNameDto> getActivePrograms() {
        return toDtos(academicProgramRepository.findByActiveTrueOrderByNameAsc());
    }

    public List<IdNameDto> getActiveServiceTypes() {
        return toDtos(serviceTypeRepository.findByActiveTrueOrderByNameAsc());
    }

    public List<IdNameDto> getActiveCourses() {
        return toDtos(accompanimentCourseRepository.findByActiveTrueOrderByNameAsc());
    }

    private static List<IdNameDto> toDtos(List<? extends CatalogItem> items) {
        return items.stream()
                .map(item -> new IdNameDto(item.getId(), item.getName()))
                .toList();
    }
}
