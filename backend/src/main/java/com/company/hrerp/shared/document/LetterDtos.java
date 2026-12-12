package com.company.hrerp.shared.document;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;

public final class LetterDtos {
    private LetterDtos() {}
    public record Appearance(@Size(max=1000) String companyAddress,@Size(max=200000) String logoBase64,
        @Size(max=500) String header,@Size(max=500) String footer,@NotBlank @Size(max=200) String title,
        @NotBlank @Size(max=15000) String body,@Size(max=1000) String signature,
        @NotBlank @Size(max=200) String signatoryName,@NotBlank @Size(max=200) String signatoryDesignation,
        @Min(9) @Max(14) int fontSize,@Min(3) @Max(15) int paragraphSpacing) implements StrictInput {}
    public record Input(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String code,
        @NotBlank @Size(max=200) String name,@NotBlank String letterType,@NotNull UUID legalEntityId,
        @NotBlank @Pattern(regexp="[a-z]{2}(-[A-Z]{2})?") String language,@NotNull LocalDate effectiveFrom,
        @Size(max=1000) String description,@NotNull @Valid Appearance appearance,
        @PositiveOrZero long expectedVersion) implements StrictInput {}
    public record Content(String name,String description,Appearance appearance) {}
    public record Template(UUID id,UUID versionId,String code,String name,String letterType,UUID legalEntityId,
        String language,int version,String status,long rowVersion,LocalDate effectiveFrom,Content configuration,String updatedAt) {}
    public record Command(@PositiveOrZero long version,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Preview(UUID selectionId) implements StrictInput {}
}
