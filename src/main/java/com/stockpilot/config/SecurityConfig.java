package com.stockpilot.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
                        .requestMatchers("/login", "/css/**", "/js/**", "/h2-console/**", "/actuator/**").permitAll()
                        .requestMatchers("/users/**", "/audit-logs/**").hasRole("ADMIN")
                        .requestMatchers("/*/delete/**").hasRole("ADMIN")
                        .requestMatchers(
                                "/suppliers/**",
                                "/customers/**",
                                "/purchase-orders/**",
                                "/sales-orders/**",
                                "/audits/**"
                        ).hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(
                                "/",
                                "/dashboard",
                                "/warehouses/**",
                                "/products/**",
                                "/stocks/**",
                                "/movements/**",
                                "/categories/**",
                                "/brands/**",
                                "/shelves/**",
                                "/shipments/**"
                        ).hasAnyRole("ADMIN", "MANAGER", "STAFF")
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
