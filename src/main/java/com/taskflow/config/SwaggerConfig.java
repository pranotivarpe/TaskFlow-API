package com.taskflow.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class SwaggerConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("TaskFlow API")
                        .description("""
                                Production-grade REST API for task and project management.

                                **How to authenticate:**
                                1. Call `POST /api/auth/register` to create an account
                                2. Call `POST /api/auth/login` to receive your JWT token
                                3. Click the **Authorize** button (🔒) above and paste: `<your-token>`
                                4. All protected endpoints will now include your token automatically

                                **Role-based access control:**
                                - `ADMIN` — full access including delete and member management
                                - `MEMBER` — create, read, update tasks/projects/comments
                                - `VIEWER` — read-only access
                                """)
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("TaskFlow")
                                .email("admin@taskflow.com")))
                .addSecurityItem(new SecurityRequirement().addList("Bearer Authentication"))
                .components(new Components()
                        .addSecuritySchemes("Bearer Authentication",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("Paste your JWT token (without 'Bearer ' prefix)")))
                .tags(List.of(
                        new Tag().name("Authentication").description("Register, login, get profile"),
                        new Tag().name("Organizations").description("Create and manage organizations"),
                        new Tag().name("Projects").description("Manage projects within an organization"),
                        new Tag().name("Tasks").description("Full task lifecycle — create, assign, filter, update, delete"),
                        new Tag().name("Comments").description("Comment threads on tasks")
                ));
    }
}
