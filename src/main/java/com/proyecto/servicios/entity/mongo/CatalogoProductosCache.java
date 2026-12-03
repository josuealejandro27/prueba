package com.proyecto.servicios.entity.mongo;

import com.proyecto.servicios.model.catalogo.ProductoDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Documento de MongoDB que actúa como caché del catálogo de productos.
 * Soporta tanto un documento snapshot único ({@code CATALOGO_PRODUCTOS})
 * como documentos individuales de productos pre-cargados en la colección
 * {@code catalogo_productos_cache}.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "catalogo_productos_cache")
public class CatalogoProductosCache {

    /** Llave fija cuando el sistema almacena un snapshot consolidado del catálogo. */
    public static final String LLAVE_UNICA = "CATALOGO_PRODUCTOS";

    public static final String BASE_URL_LOGO_OFICIAL =
            "https://gestopago.portalventas.net/sistema/images/gestopago/servicios/";
    public static final String BASE_URL_REFERENCIA_OFICIAL =
            "https://gestopago.portalventas.net/sistema/images/gestopago/referencias/";
    private static final String RUTA_LOGO_OBSOLETA = "gestopago.portalventas.net/logos/";

    @Id
    private String id;

    @Indexed
    @Field("fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    @Field("estatus_origen")
    private String estatusOrigen;

    @Field("mensaje_origen")
    private String mensajeOrigen;

    @Field("productos")
    private List<ProductoDTO> productos;

    // --- Campos para documentos individuales pre-cargados en MongoDB Atlas ---

    private String servicio;

    private String nombreProducto;

    private String producto;

    private Long idServicio;

    private Long idProducto;

    private Long idCatTipoServicio;

    private Integer tipoFront;

    private Boolean hasDigitoVerificador;

    private BigDecimal precio;

    private Boolean showAyuda;

    private String tipoReferencia;

    private String legend;

    private String urlLogo;

    private String logoUrl;

    private String upc;

    private Boolean activo;

    /**
     * Convierte un documento individual de MongoDB en un {@link ProductoDTO}.
     */
    public ProductoDTO toProductoDTO() {
        String nombreFinal = (nombreProducto != null && !nombreProducto.isBlank())
                ? nombreProducto
                : producto;

        String logoFinal = resolverUrlLogoOficial(
                idServicio,
                (logoUrl != null && !logoUrl.isBlank()) ? logoUrl : urlLogo
        );

        return ProductoDTO.builder()
                .idProducto(idProducto)
                .producto(nombreFinal)
                .servicio(servicio)
                .precio(precio)
                .idServicio(idServicio)
                .idCatTipoServicio(idCatTipoServicio)
                .tipoFront(tipoFront)
                .tipoReferencia(tipoReferencia)
                .legend(legend)
                .hasDigitoVerificador(hasDigitoVerificador)
                .showAyuda(showAyuda)
                .upc(upc)
                .activo(activo != null ? activo : Boolean.TRUE)
                .logoUrl(logoFinal)
                .referenceImageUrl(resolverUrlReferenciaOficial(idServicio))
                .build();
    }

    /**
     * Resuelve la URL oficial del logotipo en GestoPago (getServiceLogo).
     * Reemplaza rutas relativas internas o rutas obsoletas por el endpoint oficial.
     */
    public static String resolverUrlLogoOficial(Long idServicio, String logoAlmacenado) {
        if (logoAlmacenado != null && !logoAlmacenado.isBlank()) {
            String limpio = logoAlmacenado.trim();
            boolean esUrlAbsoluta = limpio.startsWith("http://") || limpio.startsWith("https://");
            if (esUrlAbsoluta && !limpio.contains(RUTA_LOGO_OBSOLETA)) {
                return limpio;
            }
        }
        return idServicio != null ? BASE_URL_LOGO_OFICIAL + idServicio + ".png" : null;
    }

    /**
     * Resuelve la URL oficial de la imagen de referencia de ayuda en GestoPago (getReferenceImage).
     */
    public static String resolverUrlReferenciaOficial(Long idServicio) {
        return idServicio != null ? BASE_URL_REFERENCIA_OFICIAL + idServicio + ".jpg" : null;
    }
}
