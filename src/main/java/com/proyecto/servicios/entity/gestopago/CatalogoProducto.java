package com.proyecto.servicios.entity.gestopago;

import com.proyecto.servicios.entity.mongo.CatalogoProductosCache;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.TypeAlias;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Entidad compatible con los documentos individuales pre-cargados en MongoDB Atlas
 * con {@code _class = "com.proyecto.servicios.entity.gestopago.CatalogoProducto"}
 * dentro de la colección {@code catalogo_productos_cache}.
 */
@Getter
@Setter
@NoArgsConstructor
@Document(collection = "catalogo_productos_cache")
@TypeAlias("com.proyecto.servicios.entity.gestopago.CatalogoProducto")
public class CatalogoProducto extends CatalogoProductosCache {
}
