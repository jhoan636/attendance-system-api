package com.aulataller.attendance.dto.attendance;

import com.aulataller.attendance.dto.common.NationalIdRules;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AttendanceRequest {

    @NotBlank(message = "El documento es obligatorio")
    @Pattern(regexp = NationalIdRules.EXISTING_PATTERN, message = NationalIdRules.EXISTING_MESSAGE)
    private String nationalId;

    @NotNull(message = "El tipo de servicio es obligatorio")
    private Long serviceTypeId;

    private Long accompanimentCourseId;

    @NotNull(message = "Las horas estimadas son obligatorias")
    @DecimalMin(value = "0", inclusive = false, message = "Las horas estimadas deben ser mayores que 0")
    @DecimalMax(value = "24", message = "Las horas estimadas no pueden superar 24")
    @Digits(integer = 2, fraction = 2, message = "Las horas estimadas admiten máximo 2 decimales")
    private BigDecimal estimatedHours;

    @NotNull(message = "Debe indicar si autoriza el envío de correos")
    private Boolean authorization;

    @Size(max = 1000, message = "Los comentarios admiten máximo 1000 caracteres")
    private String comments;
}
