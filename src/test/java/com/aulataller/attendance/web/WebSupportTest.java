package com.aulataller.attendance.web;

import com.aulataller.attendance.config.RateLimitProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Piezas pequeñas de la capa web: IP del cliente, tope de cuerpo, CORS y enmascarado de logs. */
class WebSupportTest {

    private static RateLimitProperties properties(String header) {
        return new RateLimitProperties(true, 120, 120, 30, 10, 15, header, 10_000);
    }

    private static final String AUTO = "";

    @Test
    void porDefectoMandaXRealIpAunqueElClienteEnvieXForwardedFor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Real-IP", "203.0.113.7");
        request.addHeader("X-Forwarded-For", "198.51.100.99, 10.0.0.1");

        assertThat(new ClientIpResolver(properties(AUTO)).resolve(request)).isEqualTo("203.0.113.7");
    }

    @Test
    void sinXRealIpSeUsaElUltimoValorDeXForwardedForNoElQueEscribeElCliente() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Forwarded-For", " 198.51.100.99 , 203.0.113.7 ");

        assertThat(new ClientIpResolver(properties(AUTO)).resolve(request)).isEqualTo("203.0.113.7");

        // Varias líneas de la misma cabecera: cuenta la última.
        MockHttpServletRequest twoLines = new MockHttpServletRequest();
        twoLines.addHeader("X-Forwarded-For", "198.51.100.99");
        twoLines.addHeader("X-Forwarded-For", "198.51.100.98, 203.0.113.8");

        assertThat(new ClientIpResolver(properties(AUTO)).resolve(twoLines)).isEqualTo("203.0.113.8");
    }

    @Test
    void sinCabecerasSeUsaLaIpDeLaConexion() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");

        assertThat(new ClientIpResolver(properties(AUTO)).resolve(request)).isEqualTo("10.0.0.1");
        assertThat(new ClientIpResolver(properties("X-Forwarded-For")).resolve(request)).isEqualTo("10.0.0.1");

        request.addHeader("X-Real-IP", "  ");
        request.addHeader("X-Forwarded-For", " , ");
        assertThat(new ClientIpResolver(properties(AUTO)).resolve(request)).isEqualTo("10.0.0.1");
    }

    @Test
    void conUnaCabeceraConfiguradaSoloSeLeeEsaYSuUltimoValor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Real-IP", "203.0.113.7");
        request.addHeader("X-Envoy-External-Address", "198.51.100.1, 192.0.2.44");

        assertThat(new ClientIpResolver(properties("X-Envoy-External-Address")).resolve(request))
                .isEqualTo("192.0.2.44");
    }

    @Test
    void unaCabeceraEnormeNoInflaLaClave() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Real-IP", "9".repeat(5_000));

        assertThat(new ClientIpResolver(properties(AUTO)).resolve(request)).hasSize(64);
    }

    private static MockHttpServletRequest requestWithBody(int bytes) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContent("x".repeat(bytes).getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    void elCuerpoSinContentLengthSeCortaAlPasarDelTope() throws IOException {
        assertThat(new LimitedBodyRequest(requestWithBody(200), 200).getInputStream().readAllBytes()).hasSize(200);

        assertThatThrownBy(() -> new LimitedBodyRequest(requestWithBody(200), 100).getInputStream().readAllBytes())
                .isInstanceOf(LimitedBodyRequest.LimitExceededException.class);
        assertThatThrownBy(() -> new LimitedBodyRequest(requestWithBody(200), 100).getReader().lines().count())
                .isInstanceOf(UncheckedIOException.class)
                .matches(LimitedBodyRequest::isLimitExceeded);
    }

    @Test
    void reconoceElTopeSuperadoDentroDeLaCadenaDeCausas() {
        Throwable cause = catchThrowable(
                () -> new LimitedBodyRequest(requestWithBody(10), 1).getInputStream().readAllBytes());

        HttpMessageNotReadableException wrapped = new HttpMessageNotReadableException(
                "JSON parse error", new RuntimeException(cause), new MockHttpInputMessage(new byte[0]));

        assertThat(LimitedBodyRequest.isLimitExceeded(wrapped)).isTrue();
        assertThat(LimitedBodyRequest.isLimitExceeded(new RuntimeException("otro"))).isFalse();
    }

    @Test
    void corsConOrigenesConfiguradosSoloAceptaEsos() {
        CorsConfiguration configuration = ApiCorsFilter
                .source("https://asistencia.example, https://*.vercel.app")
                .getCorsConfiguration(new MockHttpServletRequest("GET", "/api/health"));

        assertThat(configuration).isNotNull();
        assertThat(configuration.checkOrigin("https://asistencia.example")).isEqualTo("https://asistencia.example");
        assertThat(configuration.checkOrigin("https://rama-1.vercel.app")).isEqualTo("https://rama-1.vercel.app");
        assertThat(configuration.checkOrigin("https://otro.example")).isNull();
        assertThat(configuration.checkHttpMethod(HttpMethod.POST)).isNotNull();
        assertThat(configuration.checkHttpMethod(HttpMethod.DELETE)).isNull();
        assertThat(configuration.getExposedHeaders()).contains(HttpHeaders.RETRY_AFTER);
    }

    @Test
    void corsPorDefectoAceptaCualquierOrigen() {
        CorsConfiguration configuration = ApiCorsFilter.source("*")
                .getCorsConfiguration(new MockHttpServletRequest("GET", "/api/health"));

        assertThat(configuration).isNotNull();
        assertThat(configuration.checkOrigin("https://cualquiera.example")).isEqualTo("*");
    }

    @Test
    void elDocumentoSeEnmascaraEnLosLogs() {
        assertThat(LogMask.document("1234567890")).isEqualTo("***890");
        assertThat(LogMask.document("123456")).isEqualTo("***");
        assertThat(LogMask.document(null)).isEqualTo("***");
    }
}
