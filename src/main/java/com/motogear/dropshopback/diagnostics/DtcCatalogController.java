package com.motogear.dropshopback.diagnostics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

@RestController
public class DtcCatalogController {
    public static final String CATALOG = "/api/v1/dtc/catalog";
    public static final String ADMIN = "/api/dtc/admin";
    private final DtcCatalogRepository repository;
    private final ObjectMapper json;

    public DtcCatalogController(DtcCatalogRepository repository, ObjectMapper json) {
        this.repository = repository;
        this.json = json;
    }

    @GetMapping(path = CATALOG, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> catalog(WebRequest request, HttpServletResponse response)
            throws JsonProcessingException, NoSuchAlgorithmException {
        byte[] body = json.writeValueAsBytes(new Catalog(1, repository.findAll()));
        String etag = "W/\"" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body)) + "\"";
        response.setHeader("Cache-Control", CacheControl.noStore().cachePrivate().getHeaderValue());
        if (request.checkNotModified(etag)) {
            return null;
        }
        return ResponseEntity.ok().eTag(etag).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    @GetMapping(ADMIN)
    public List<DtcCatalogRepository.Entry> list() {
        return repository.findAll();
    }

    @PostMapping(ADMIN)
    public ResponseEntity<Void> create(@Valid @RequestBody WriteRequest request) throws JsonProcessingException {
        try {
            repository.insert(request.model(), request.guide());
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "DTC already exists for this model", e);
        }
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PutMapping(ADMIN + "/{model}/{code}")
    public ResponseEntity<Void> update(@PathVariable String model, @PathVariable String code,
                                       @Valid @RequestBody WriteRequest request) throws JsonProcessingException {
        if (!Objects.equals(model, request.model()) || !Objects.equals(code, request.guide().code())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DTC model and code must match the URL");
        }
        if (!repository.update(model, request.guide())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "DTC not found");
        }
        return ResponseEntity.noContent().build();
    }

    public record Catalog(int schemaVersion, List<DtcCatalogRepository.Entry> entries) {}

    public record WriteRequest(
            @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,63}") String model,
            @NotNull @Valid DtcGuide guide
    ) {}
}
