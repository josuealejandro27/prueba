package com.proyecto.servicios.repositorys.mongo;

import com.proyecto.servicios.entity.gestopago.CatalogoProducto;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio de MongoDB para consultar los productos individuales
 * almacenados en la colección 'catalogo_productos_cache'.
 */
@Repository
public interface CatalogoProductoRepository extends MongoRepository<CatalogoProducto, String> {

    List<CatalogoProducto> findByIdServicio(Long idServicio);

    Optional<CatalogoProducto> findByIdProducto(Long idProducto);
}
