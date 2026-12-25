package com.stockpilot.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.ignoringRequestMatchers("/h2-console/**"))
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                .authorizeHttpRequests(auth -> auth
                        // Herkese açık
                        .requestMatchers("/login", "/css/**", "/js/**", "/h2-console/**", "/actuator/**").permitAll()

                        // Ortak Dashboard (3 rol)
                        .requestMatchers(HttpMethod.GET, "/", "/dashboard").hasAnyRole("ADMIN", "MANAGER", "STAFF")

                        // ADMIN (Sistem ve Altyapı Yöneticisi)
                        .requestMatchers("/users/**", "/audit-logs/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/warehouses", "/shelves").hasAnyRole("ADMIN", "MANAGER", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/warehouses/**", "/shelves/**").hasRole("ADMIN")

                        // MANAGER (Katalog, Ticari Planlama ve Denetim)
                        .requestMatchers(HttpMethod.GET, "/products", "/audits").hasAnyRole("MANAGER", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/products/**", "/audits/**").hasRole("MANAGER")
                        .requestMatchers(HttpMethod.POST, "/purchase-orders/*/receive").hasRole("STAFF")
                        .requestMatchers(
                                "/categories/**",
                                "/brands/**",
                                "/suppliers/**",
                                "/customers/**",
                                "/purchase-orders/**",
                                "/sales-orders/**"
                        ).hasRole("MANAGER")

                        // STAFF (Depo Saha Operasyon Personeli)
                        .requestMatchers(HttpMethod.GET, "/stocks", "/movements", "/shipments").hasAnyRole("MANAGER", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/shipments/delete/**").denyAll()
                        .requestMatchers(HttpMethod.POST, "/stocks/**", "/shipments/**").hasRole("STAFF")

                        .anyRequest().authenticated()
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/", true)
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                );

        return http.build();
    }
}
