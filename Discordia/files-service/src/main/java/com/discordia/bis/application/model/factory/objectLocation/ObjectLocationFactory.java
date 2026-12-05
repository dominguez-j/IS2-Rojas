package com.discordia.bis.application.model.factory.objectLocation;

import com.discordia.bis.application.model.valueObject.ObjectLocation;
import com.discordia.bis.application.model.valueObject.Promotion;
import com.discordia.bis.application.model.valueObject.UploadControl;
import java.util.Optional;

/** Traduce registros de coordinación a ubicaciones GCS; no comprueba existencia en el bucket. */
public interface ObjectLocationFactory {
  /**
   * @param uploadControl control no nulo cuyo origen puede ser desconocido
   * @return origen conocido o vacío para una cancelación anterior a la carga
   */
  Optional<ObjectLocation> fromUploadControl(UploadControl uploadControl);

  /**
   * @param promotion intento no nulo con destino registrado
   * @return destino de ese intento, sin afirmar que la copia terminó
   */
  ObjectLocation fromPromotion(Promotion promotion);
}
