package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;

/** Puerto GCS por versión exacta. No modifica PostgreSQL ni elimina el original al promover. */
public interface ImageStorage {
  /**
   * Exige bucket pendiente autorizado y consulta GCS por bucket/clave/generación exactos. Si la
   * versión existe y su tamaño no está entre 1 y 5.000.000 bytes, devuelve ese tamaño con un array
   * vacío sin descargar; no es una descarga exitosa de un archivo vacío. Para tamaño admisible
   * exige leer exactamente los bytes declarados. No modifica GCS ni PostgreSQL.
   *
   * @param source origen no nulo de la operación
   * @return tamaño y bytes disponibles de esa versión
   * @throws RuntimeException si el bucket no está autorizado, la generación no existe, falta el
   *     tamaño o la lectura falla/no progresa/no coincide con el tamaño informado
   */
  SourceImage read(ObjectVersion source);

  /**
   * Exige origen permitido y aprobación del archivo. Copia con fuente exacta y destino ausente;
   * ante 412 consulta el objeto vivo de destino y solo lo recupera si tiene bucket/clave esperados,
   * generación positiva, tamaño/MIME coincidentes y el mapa exacto de metadatos de procedencia del
   * upload y su generación de origen. Un marcador o destino ajeno falla. Conserva el original. No
   * registra promotion en PostgreSQL; el usecase registra autorización antes y copia después.
   *
   * @param upload intento de carga no nulo con UUID no reutilizable
   * @param destinationBucket bucket validado autorizado, no vacío
   * @param validation validación no nula del archivo
   * @return versión del destino creado o recuperado
   * @throws RuntimeException si el origen/destino no están autorizados, la imagen no está aprobada,
   *     GCS falla o no se puede comprobar la procedencia, versión, tamaño y MIME del destino
   */
  ObjectVersion promote(ImageUpload upload, String destinationBucket, ImageValidation validation);
}
