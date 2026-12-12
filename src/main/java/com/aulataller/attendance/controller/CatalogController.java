package com.aulataller.attendance.controller;

import com.aulataller.attendance.dto.common.IdNameDto;
import com.aulataller.attendance.service.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Los cuatro catálogos que usa el kiosko. Cambian muy poco, así que el navegador puede
 * guardarlos 5 minutos: menos peticiones y menos despertares del servicio.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CatalogController {

    private static final String CACHE_CONTROL = "public, max-age=300";

    private final CatalogService catalogService;

    @GetMapping("/campuses")
    public ResponseEntity<List<IdNameDto>> getCampuses() {
        return cacheable(catalogService.getActiveCampuses());
    }

    @GetMapping("/academic-programs")
    public ResponseEntity<List<IdNameDto>> getAcademicPrograms() {
        return cacheable(catalogService.getActivePrograms());
    }

    @GetMapping("/service-types")
    public ResponseEntity<List<IdNameDto>> getServiceTypes() {
        return cacheable(catalogService.getActiveServiceTypes());
    }

    @GetMapping("/accompaniment-courses")
    public ResponseEntity<List<IdNameDto>> getAccompanimentCourses() {
        return cacheable(catalogService.getActiveCourses());
    }

    private static ResponseEntity<List<IdNameDto>> cacheable(List<IdNameDto> body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL)
                .body(body);
    }
}
