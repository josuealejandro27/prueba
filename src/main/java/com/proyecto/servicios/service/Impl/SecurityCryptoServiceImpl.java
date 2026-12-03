package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.service.SecurityCryptoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Implementación de los servicios criptográficos para seguridad interna:
 * - Generación de OTP criptográficamente segura.
 * - Hash y validación segura con HMAC-SHA-256 contra timing attacks.
 * - Algoritmo TOTP (RFC 6238 / HMAC-SHA1) compatible con Google Authenticator.
 * - Cifrado autenticado AES-256-GCM con IV único por mensaje y autenticación AEAD.
 */
@Service
@Slf4j
public class SecurityCryptoServiceImpl implements SecurityCryptoService {

    private static final String HMAC_SHA256_ALGORITHM = "HmacSHA256";
    private static final String HMAC_SHA1_ALGORITHM = "HmacSHA1";
    private static final String AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final long TOTP_TIME_STEP_SECONDS = 30L;
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final String ISSUER_TOTP = "PlataformaComercioBancario";

    private final String otpSecretKey;
    private final byte[] aesKeyBytes;
    private final SecureRandom secureRandom;

    public SecurityCryptoServiceImpl(
            @Value("${app.security.otp.secret:clave_secreta_otp_por_defecto_de_al_menos_32_bytes_segura_2026}") String otpSecretKey,
            @Value("${app.security.crypto.aes-key:clave_aes_gcm_interna_de_al_menos_32_bytes_segura_2026}") String aesKey) {
        this.otpSecretKey = otpSecretKey;
        this.secureRandom = new SecureRandom();
        this.aesKeyBytes = derivarClave256Bits(aesKey);
    }

    @Override
    public String generarCodigoOtp() {
        int numero = secureRandom.nextInt(1_000_000);
        return String.format("%06d", numero);
    }

    @Override
    public String calcularHmacOtp(String codigoPlano) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256_ALGORITHM);
            SecretKeySpec secretKeySpec = new SecretKeySpec(otpSecretKey.getBytes(StandardCharsets.UTF_8), HMAC_SHA256_ALGORITHM);
            mac.init(secretKeySpec);
            byte[] hashBytes = mac.doFinal(codigoPlano.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (Exception e) {
            log.error("Error al calcular hash HMAC-SHA-256 para OTP: {}", e.getMessage());
            throw new IllegalStateException("Error criptográfico calculando HMAC para OTP", e);
        }
    }

    @Override
    public boolean validarHmacOtp(String codigoPlano, String hashEsperado) {
        if (codigoPlano == null || hashEsperado == null) {
            return false;
        }
        String hashCalculado = calcularHmacOtp(codigoPlano.trim());
        return MessageDigest.isEqual(
                hashCalculado.getBytes(StandardCharsets.UTF_8),
                hashEsperado.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    @Override
    public String cifrarAesGcm(String textoPlano) {
        if (textoPlano == null) {
            return null;
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            SecretKeySpec keySpec = new SecretKeySpec(aesKeyBytes, "AES");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, parameterSpec);

            byte[] cipherText = cipher.doFinal(textoPlano.getBytes(StandardCharsets.UTF_8));

            ByteBuffer byteBuffer = ByteBuffer.allocate(iv.length + cipherText.length);
            byteBuffer.put(iv);
            byteBuffer.put(cipherText);

            return Base64.getEncoder().encodeToString(byteBuffer.array());
        } catch (Exception e) {
            log.error("Error al cifrar información sensible con AES-GCM: {}", e.getMessage());
            throw new IllegalStateException("Fallo en el cifrado de datos sensibles", e);
        }
    }

    @Override
    public String descifrarAesGcm(String textoCifradoBase64) {
        if (textoCifradoBase64 == null) {
            return null;
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(textoCifradoBase64);
            if (decoded.length < GCM_IV_LENGTH_BYTES + (GCM_TAG_LENGTH_BITS / 8)) {
                throw new IllegalArgumentException("El contenido cifrado no contiene longitud suficiente para IV y tag GCM");
            }

            ByteBuffer byteBuffer = ByteBuffer.wrap(decoded);
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            byteBuffer.get(iv);

            byte[] cipherText = new byte[byteBuffer.remaining()];
            byteBuffer.get(cipherText);

            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            SecretKeySpec keySpec = new SecretKeySpec(aesKeyBytes, "AES");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, parameterSpec);

            byte[] plainTextBytes = cipher.doFinal(cipherText);
            return new String(plainTextBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("Error al descifrar información sensible con AES-GCM: {}", e.getMessage());
            throw new IllegalStateException("Fallo en el descifrado de datos sensibles", e);
        }
    }

    @Override
    public String generarSecretoTotpBase32(String identificadorUsuario) {
        if (identificadorUsuario == null || identificadorUsuario.isBlank()) {
            throw new IllegalArgumentException("El identificador de usuario es obligatorio para derivar el secreto TOTP");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256_ALGORITHM);
            SecretKeySpec secretKeySpec = new SecretKeySpec(otpSecretKey.getBytes(StandardCharsets.UTF_8), HMAC_SHA256_ALGORITHM);
            mac.init(secretKeySpec);
            byte[] rawHmac = mac.doFinal(("TOTP-GA:" + identificadorUsuario.trim().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
            // 20 bytes (160 bits) es la longitud estándar para TOTP SHA-1 en Google Authenticator (32 caracteres Base32)
            byte[] secret20Bytes = Arrays.copyOf(rawHmac, 20);
            return encodeBase32(secret20Bytes);
        } catch (Exception e) {
            throw new IllegalStateException("Error derivando secreto TOTP para Google Authenticator", e);
        }
    }

    @Override
    public String construirOtpAuthUri(String correoUsuario, String secretoBase32) {
        String cuenta = correoUsuario != null ? correoUsuario.trim() : "usuario";
        String label = URLEncoder.encode(ISSUER_TOTP + ":" + cuenta, StandardCharsets.UTF_8).replace("+", "%20");
        String issuerEncoded = URLEncoder.encode(ISSUER_TOTP, StandardCharsets.UTF_8);
        return String.format("otpauth://totp/%s?secret=%s&issuer=%s&algorithm=SHA1&digits=6&period=30",
                label, secretoBase32, issuerEncoded);
    }

    @Override
    public String generarCodigoTotpActual(String secretoBase32) {
        long timeWindow = Instant.now().getEpochSecond() / TOTP_TIME_STEP_SECONDS;
        return calcularTotpParaVentana(secretoBase32, timeWindow);
    }

    @Override
    public boolean validarCodigoTotp(String secretoBase32, String codigoIngresado) {
        if (secretoBase32 == null || secretoBase32.isBlank() || codigoIngresado == null || !codigoIngresado.trim().matches("^\\d{6}$")) {
            return false;
        }
        String codigoLimpio = codigoIngresado.trim();
        long currentWindow = Instant.now().getEpochSecond() / TOTP_TIME_STEP_SECONDS;
        // Tolerancia de ±1 ventana de 30 segundos por desfase de reloj (RFC 6238)
        for (long offset = -1; offset <= 1; offset++) {
            String esperado = calcularTotpParaVentana(secretoBase32, currentWindow + offset);
            if (MessageDigest.isEqual(
                    esperado.getBytes(StandardCharsets.UTF_8),
                    codigoLimpio.getBytes(StandardCharsets.UTF_8))) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("java:S4790") // Sonar: TOTP RFC 6238 exige HMAC-SHA1 para interoperabilidad estándar con Google Authenticator
    private String calcularTotpParaVentana(String secretoBase32, long timeWindow) {
        try {
            byte[] keyBytes = decodeBase32(secretoBase32);
            byte[] data = ByteBuffer.allocate(8).putLong(timeWindow).array();

            Mac mac = Mac.getInstance(HMAC_SHA1_ALGORITHM);
            SecretKeySpec signKey = new SecretKeySpec(keyBytes, HMAC_SHA1_ALGORITHM);
            mac.init(signKey);
            byte[] hash = mac.doFinal(data);

            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);

            int otp = binary % 1_000_000;
            return String.format("%06d", otp);
        } catch (Exception e) {
            throw new IllegalStateException("Error calculando código TOTP RFC 6238", e);
        }
    }

    private static String encodeBase32(byte[] bytes) {
        StringBuilder result = new StringBuilder((bytes.length * 8 + 4) / 5);
        int buffer = bytes[0];
        int next = 1;
        int bitsLeft = 8;
        while (bitsLeft > 0 || next < bytes.length) {
            if (bitsLeft < 5) {
                if (next < bytes.length) {
                    buffer <<= 8;
                    buffer |= (bytes[next++] & 0xFF);
                    bitsLeft += 8;
                } else {
                    int pad = 5 - bitsLeft;
                    buffer <<= pad;
                    bitsLeft += pad;
                }
            }
            int index = 0x1F & (buffer >> (bitsLeft - 5));
            bitsLeft -= 5;
            result.append(BASE32_ALPHABET.charAt(index));
        }
        return result.toString();
    }

    private static byte[] decodeBase32(String base32) {
        String clean = base32.trim().replace("=", "").toUpperCase(Locale.ROOT);
        int byteCount = clean.length() * 5 / 8;
        byte[] result = new byte[byteCount];
        int buffer = 0;
        int bitsLeft = 0;
        int index = 0;
        for (int i = 0; i < clean.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(clean.charAt(i));
            if (val < 0) {
                throw new IllegalArgumentException("Carácter Base32 inválido: " + clean.charAt(i));
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                result[index++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return result;
    }

    private byte[] derivarClave256Bits(String clave) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return sha256.digest(clave.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible", e);
        }
    }
}
