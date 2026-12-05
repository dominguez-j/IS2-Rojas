package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import com.discordia.server.adapter.in.web.dto.category.CreateCategoryRequest;
import com.discordia.server.adapter.in.web.dto.category.UpdateCategoryRequest;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.domain.model.Category;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers/")
@RequiredArgsConstructor
@Tag(name = "Categories", description = "Organización de canales en categorías")
public class CategoryController {

  private final CategoryApplicationService categoryService;
  private final CategoryResponseMapper categoryMapper;

  @PostMapping("/categories")
  @BearerOperation(
      summary = "Crear una categoría",
      description = "Crea una categoría dentro de un servidor. Solo el propietario puede hacerlo.")
  @ApiResponse(
      responseCode = "201",
      description = "Categoría creada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = CategoryResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(
      code = "403",
      description = "Solo el propietario puede administrar las categorías")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(
      code = "409",
      description = "Ya existe una categoría con ese nombre en el servidor")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<CategoryResponse> createCategory(
      @Valid @RequestBody CreateCategoryRequest request, Principal principal) {
    Category category =
        categoryService.createCategory(request.serverId(), request.name(), principal.getName());
    return ResponseEntity.status(HttpStatus.CREATED).body(categoryMapper.toResponse(category));
  }

  @GetMapping("/{serverId}/categories")
  @BearerOperation(
      summary = "Listar categorías de un servidor",
      description = "Devuelve las categorías del servidor indicado, ordenadas.")
  @ApiResponse(
      responseCode = "200",
      description = "Listado de categorías",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = CategoryResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<List<CategoryResponse>> getCategoriesByServer(@PathVariable UUID serverId) {
    List<CategoryResponse> categories =
        categoryService.getCategoriesByServer(serverId).stream()
            .map(categoryMapper::toResponse)
            .toList();
    return ResponseEntity.ok(categories);
  }

  @PatchMapping("/categories/{id}")
  @BearerOperation(
      summary = "Actualizar una categoría",
      description = "Renombra y/o reordena la categoría. Solo el propietario puede modificarla.")
  @ApiResponse(
      responseCode = "200",
      description = "Categoría actualizada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = CategoryResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(
      code = "403",
      description = "Solo el propietario puede administrar las categorías")
  @ProblemResponse(code = "404", description = "No existe una categoría con ese id")
  @ProblemResponse(
      code = "409",
      description = "Ya existe una categoría con ese nombre en el servidor")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<CategoryResponse> updateCategory(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateCategoryRequest request,
      Principal principal) {
    Category updated =
        categoryService.updateCategory(id, request.name(), request.position(), principal.getName());
    return ResponseEntity.ok(categoryMapper.toResponse(updated));
  }

  @DeleteMapping("/categories/{id}")
  @BearerOperation(
      summary = "Eliminar una categoría",
      description =
          "Elimina la categoría; sus canales pasan a la sección general. Solo el propietario puede eliminarla.")
  @ApiResponse(responseCode = "204", description = "Categoría eliminada")
  @UnauthorizedResponse
  @ProblemResponse(
      code = "403",
      description = "Solo el propietario puede administrar las categorías")
  @ProblemResponse(code = "404", description = "No existe una categoría con ese id")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<Void> deleteCategory(@PathVariable UUID id, Principal principal) {
    categoryService.deleteCategory(id, principal.getName());
    return ResponseEntity.noContent().build();
  }
}
