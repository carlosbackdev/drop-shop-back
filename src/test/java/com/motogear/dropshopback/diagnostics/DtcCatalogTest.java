package com.motogear.dropshopback.diagnostics;

import com.motogear.dropshopback.config.SecurityConfig;
import com.motogear.dropshopback.users.components.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.motogear.dropshopback.diagnostics.DtcCatalogController.ADMIN;
import static com.motogear.dropshopback.diagnostics.DtcCatalogController.CATALOG;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DtcCatalogController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "dtc.catalog.key=dtc-test-key",
        "scraping.api.url=http://localhost:3001",
        "front.url=https://motogear.es",
        "front.url.www=https://www.motogear.es",
        "front.admin.security.url=https://admin.motogear.es"
})
class DtcCatalogTest {
    private static final String KEY_HEADER = "X-MotoGear-Catalog-Key";
    private static final String APP_KEY = "dtc-test-key";
    private static final String MODEL = "kawasaki-er6n";
    private static final String WRITE_REQUEST = """
            {
              "model": "kawasaki-er6n",
              "guide": {
                "code": "P1103", "title": "Sensor de posición del acelerador (TPS)",
                "system": "Cuerpo de mariposas", "confidence": "confirmed",
                "symptoms": [], "causes": [], "safety": [], "checks": [],
                "manual": {"section": "", "chapterPages": "", "pdfPages": ""}
              }
            }
            """;

    @Autowired private MockMvc mvc;
    @MockitoBean private DtcCatalogRepository repository;
    @MockitoBean private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private UserDetailsService userDetailsService;

    @Test
    void catalogSupportsConditionalRequestsWithCorrectKey() throws Exception {
        var guide = new DtcGuide("P1103", "Sensor de posición del acelerador (TPS)",
                "Cuerpo de mariposas", "confirmed", null, List.of(), List.of(), List.of(), List.of(),
                new DtcGuide.Manual("", "", ""));
        when(repository.findAll()).thenReturn(List.of(new DtcCatalogRepository.Entry(MODEL, guide)));

        String etag = mvc.perform(get(CATALOG).header(KEY_HEADER, APP_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schemaVersion").value(1))
                .andExpect(jsonPath("$.entries[0].guide.code").value("P1103"))
                .andExpect(jsonPath("$.entries[0].guide.checks").isArray())
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(header().exists("ETag"))
                .andReturn().getResponse().getHeader("ETag");
        mvc.perform(get(CATALOG).header(KEY_HEADER, APP_KEY).header("If-None-Match", etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string("Cache-Control", "no-store, private"));
        mvc.perform(get(CATALOG).header("If-None-Match", etag)).andExpect(status().isForbidden());
    }

    @Test
    void rejectsMissingOrWrongKeyAndKeepsAdminSeparate() throws Exception {
        mvc.perform(get(CATALOG)).andExpect(status().isForbidden());
        mvc.perform(get(CATALOG).header(KEY_HEADER, "wrong-key")).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN).header(KEY_HEADER, APP_KEY)).andExpect(status().isForbidden());
        verifyNoInteractions(repository);

        when(repository.findAll()).thenReturn(List.of());
        mvc.perform(get(ADMIN).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void onlyAdminCanWriteAndCatalogNeverAcceptsWrites() throws Exception {
        mvc.perform(post(ADMIN).header("Origin", "https://admin.motogear.es")
                        .contentType("application/json").content(WRITE_REQUEST))
                .andExpect(status().isForbidden());
        mvc.perform(post(ADMIN).with(user("customer").roles("USER"))
                        .contentType("application/json").content(WRITE_REQUEST))
                .andExpect(status().isForbidden());
        mvc.perform(post(CATALOG).with(user("admin").roles("ADMIN"))
                        .contentType("application/json").content(WRITE_REQUEST))
                .andExpect(status().isForbidden());
        verifyNoInteractions(repository);
    }

    @Test
    void adminCanCreateAndEditButCannotEditAnotherKey() throws Exception {
        mvc.perform(post(ADMIN).with(user("admin").roles("ADMIN"))
                        .contentType("application/json").content(WRITE_REQUEST))
                .andExpect(status().isCreated());
        verify(repository).insert(eq(MODEL), any(DtcGuide.class));

        when(repository.update(eq(MODEL), any(DtcGuide.class))).thenReturn(true);
        mvc.perform(put(ADMIN + "/kawasaki-er6n/P1103").with(user("admin").roles("ADMIN"))
                        .contentType("application/json").content(WRITE_REQUEST))
                .andExpect(status().isNoContent());
        mvc.perform(put(ADMIN + "/kawasaki-er6n/P0120").with(user("admin").roles("ADMIN"))
                        .contentType("application/json").content(WRITE_REQUEST))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidGuidesAndConflictingKeysAreRejected() throws Exception {
        mvc.perform(post(ADMIN).with(user("admin").roles("ADMIN"))
                        .contentType("application/json").content(WRITE_REQUEST.replace("\"P1103\"", "\"invalid\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);

        doThrow(new DuplicateKeyException("duplicate")).when(repository).insert(eq(MODEL), any(DtcGuide.class));
        mvc.perform(post(ADMIN).with(user("admin").roles("ADMIN"))
                        .contentType("application/json").content(WRITE_REQUEST))
                .andExpect(status().isConflict());
    }
}
