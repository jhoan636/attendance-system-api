package com.aulataller.attendance.dto.user;

import com.aulataller.attendance.dto.common.NationalIdRules;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

/** Los tamaños máximos son los de las columnas de {@code users} y {@code role_access_codes}. */
@Data
public class CreateUserRequest {
    @NotBlank(message = "El documento es obligatorio")
    @Pattern(regexp = NationalIdRules.NEW_PATTERN, message = NationalIdRules.NEW_MESSAGE)
    private String nationalId;

    @NotBlank(message = "El nombre es obligatorio")
    @Size(max = 100, message = "El nombre admite máximo 100 caracteres")
    private String firstName;

    @NotBlank(message = "El apellido es obligatorio")
    @Size(max = 100, message = "El apellido admite máximo 100 caracteres")
    private String lastName;

    @NotBlank(message = "El correo es obligatorio")
    @Email(message = "El correo no tiene un formato válido")
    @Size(max = 150, message = "El correo admite máximo 150 caracteres")
    private String email;

    @NotBlank(message = "El teléfono es obligatorio")
    @Size(max = 20, message = "El teléfono admite máximo 20 caracteres")
    private String phone;

    private Long campusId;
    private Long academicProgramId;

    @Min(value = 1, message = "El semestre debe estar entre 1 y 10")
    @Max(value = 10, message = "El semestre debe estar entre 1 y 10")
    private Integer semester;

    @ToString.Exclude
    @Size(max = 50, message = "El código de acceso admite máximo 50 caracteres")
    private String roleAccessCode;
}
