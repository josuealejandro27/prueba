package com.proyecto.servicios.repositorys.mongo;

import com.proyecto.servicios.entity.gestopago.CatalogoProducto;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para consultar los documentos individuales del catálogo en MongoDB.
 */
@Repository
public interface CatalogoProductoIndividualRepository extends MongoRepository<CatalogoProducto, String> {
    Optional<CatalogoProducto> findByIdProducto(Long idProducto);
    List<CatalogoProducto> findByIdServicio(Long idServicio);
}
