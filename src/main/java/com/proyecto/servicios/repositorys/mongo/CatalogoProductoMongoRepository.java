package com.proyecto.servicios.repositorys.mongo;

import com.proyecto.servicios.entity.gestopago.CatalogoProducto;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio MongoDB para consultar productos individuales pre-poblados
 * en la colección {@code catalogo_productos_cache}.
 */
@Repository
public interface CatalogoProductoMongoRepository extends MongoRepository<CatalogoProducto, String> {

    Optional<CatalogoProducto> findByIdProducto(Long idProducto);

    List<CatalogoProducto> findByIdServicio(Long idServicio);
}
