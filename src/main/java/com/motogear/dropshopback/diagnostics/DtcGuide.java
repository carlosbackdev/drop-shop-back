package com.motogear.dropshopback.diagnostics;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record DtcGuide(
        @NotBlank @Pattern(regexp = "[PBCU][0-9A-F]{4}") String code,
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 200) String system,
        @NotBlank @Pattern(regexp = "confirmed|pending") String confidence,
        @Valid Details details,
        @NotNull @Size(max = 30) List<@NotBlank @Size(max = 1500) String> symptoms,
        @NotNull @Size(max = 30) List<@NotBlank @Size(max = 1500) String> causes,
        @NotNull @Size(max = 30) List<@NotBlank @Size(max = 1500) String> safety,
        @NotNull @Size(max = 30) List<@Valid @NotNull Check> checks,
        @NotNull @Valid Manual manual
) {
    public record Details(
            @NotNull @Size(max = 40) String serviceCode,
            @NotBlank @Pattern(regexp = "ALTA|MEDIA|BAJA") String confidence,
            @NotBlank @Size(max = 2000) String evidence
    ) {}

    public record Check(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 1500) String instruction,
            @NotBlank @Size(max = 1500) String expected
    ) {}

    public record Manual(
            @NotNull @Size(max = 250) String section,
            @NotNull @Size(max = 100) String chapterPages,
            @NotNull @Size(max = 100) String pdfPages
    ) {}
}
