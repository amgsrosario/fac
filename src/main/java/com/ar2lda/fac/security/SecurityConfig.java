package com.ar2lda.fac.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import static com.ar2lda.fac.model.PermissaoFuncional.*;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BoundedBCryptPasswordEncoder();
    }

    @Bean
    SecretKey jwtSecretKey(@Value("${fac.security.jwt.secret:}") String configuredSecret, SecuritySettings settings) {
        settings.validateSecret(configuredSecret);
        byte[] keyBytes = configuredSecret.isBlank()
                ? randomKey()
                : sha256(configuredSecret);
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey secretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey secretKey, SessionVersionValidator sessionVersionValidator) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        var defaultClaims = org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter.withDefaults(java.util.Map.of());
        decoder.setClaimSetConverter(claims -> {
            if (!(claims.get("sub") instanceof String) || !(claims.get("iss") instanceof String)
                    || !(claims.get("exp") instanceof java.util.Date))
                throw new org.springframework.security.oauth2.jwt.BadJwtException("Token invalido");
            return defaultClaims.convert(claims);
        });
        JwtContractValidator contract = new JwtContractValidator();
        var temporal = JwtValidators.createDefaultWithIssuer("fac");
        decoder.setJwtValidator(jwt -> {
            var result = contract.validate(jwt);
            if (result.hasErrors()) return result;
            result = temporal.validate(jwt);
            return result.hasErrors() ? result : sessionVersionValidator.validate(jwt);
        });
        return decoder;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecuritySettings settings,
            AdministrativeAccessDeniedHandler accessDeniedHandler
    ) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (settings.enabled()) {
            http.authorizeHttpRequests(auth -> auth
                            .requestMatchers(HttpMethod.POST, "/auth/login").permitAll()
                            .requestMatchers("/actuator/health").permitAll()
                            .requestMatchers("/utilizadores/**", "/empresa/**").hasAuthority(CONFIGURACAO_GERIR.name())
                            .requestMatchers(HttpMethod.POST, "/importacoes/**").hasAuthority(DADOS_MESTRES_IMPORTAR.name())
                            .requestMatchers(HttpMethod.DELETE, "/importacoes/**").hasAuthority(DADOS_MESTRES_IMPORTAR.name())
                            .requestMatchers(HttpMethod.GET, "/importacoes/clientes/modelo", "/importacoes/artigos/modelo").hasAuthority(DADOS_MESTRES_EXPORTAR.name())
                            .requestMatchers(HttpMethod.GET, "/exportacoes/**").hasAuthority(DADOS_MESTRES_EXPORTAR.name())
                            .requestMatchers(HttpMethod.POST, "/documentos-financeiros/*/anular").hasAuthority(DOCUMENTO_ANULAR.name())
                            .requestMatchers("/recebimentos-por-conta/**").hasAuthority(TESOURARIA_GERIR.name())
                            .requestMatchers(HttpMethod.POST, "/documentos-financeiros").hasAuthority(TESOURARIA_GERIR.name())
                            .requestMatchers(HttpMethod.POST, "/clientes", "/artigos").hasAuthority(MESTRES_GERIR.name())
                            .requestMatchers(HttpMethod.PUT, "/clientes/**", "/artigos/**").hasAuthority(MESTRES_GERIR.name())
                            .requestMatchers(HttpMethod.DELETE, "/clientes/**", "/artigos/**").hasAuthority(MESTRES_GERIR.name())
                            .requestMatchers(HttpMethod.POST, configurationPaths()).hasAuthority(CONFIGURACAO_GERIR.name())
                            .requestMatchers(HttpMethod.PUT, configurationPaths()).hasAuthority(CONFIGURACAO_GERIR.name())
                            .requestMatchers(HttpMethod.DELETE, configurationPaths()).hasAuthority(CONFIGURACAO_GERIR.name())
                            .anyRequest().authenticated())
                    .oauth2ResourceServer(oauth -> oauth
                            .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                            .authenticationEntryPoint((request, response, exception) -> {
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                                response.setContentType("application/json");
                                response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Autenticacao necessaria ou expirada\"}");
                            })
                            .accessDeniedHandler(accessDeniedHandler));
        } else {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }
        return http.build();
    }

    private String[] configurationPaths() {
        return new String[]{
                "/empresa/**", "/parametros-aplicacao/**", "/parametros-cliente/**",
                "/parametros-documento-comercial/**", "/utilizadores/**", "/armazens/**",
                "/codpostal/**", "/familias/**", "/freguesias/**", "/iva-saft/**",
                "/motivos-isencao/**", "/moedas/**", "/mpagamentos/**", "/paises/**",
                "/p-pagamentos/**", "/riva/**", "/tipos-documento/**",
                "/tipos-taxa-iva/**", "/transportes/**"
        };
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("authorities");
        authorities.setAuthorityPrefix("");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    private byte[] randomKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 indisponivel", exception);
        }
    }
}
