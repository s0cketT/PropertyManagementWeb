package org.example.propertymanagement.infrastructure.config;

import org.example.propertymanagement.security.StaffAccessDeniedHandler;
import org.example.propertymanagement.security.StaffLoginSuccessHandler;
import org.example.propertymanagement.security.SupabaseAuthenticationProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SupabaseAuthenticationProvider supabaseAuthenticationProvider,
            StaffLoginSuccessHandler staffLoginSuccessHandler,
            StaffAccessDeniedHandler staffAccessDeniedHandler) throws Exception {
        http
                .authenticationProvider(supabaseAuthenticationProvider)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/css/**", "/js/**", "/login", "/error").permitAll()
                        .requestMatchers("/").authenticated()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/manager/**").hasAnyRole("MANAGER", "ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex.accessDeniedHandler(staffAccessDeniedHandler))
                .formLogin(form -> form
                        .loginPage("/login")
                        .permitAll()
                        .successHandler(staffLoginSuccessHandler))
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .permitAll());
        return http.build();
    }
}
