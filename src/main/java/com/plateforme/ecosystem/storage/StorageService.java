package com.plateforme.ecosystem.storage;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

public interface StorageService {

    /**
     * Stockage public simulé ou R2 ; retourne une URL utilisable côté client.
     */
    String uploadPublicFile(String objectKey, InputStream inputStream, long contentLength, String contentType)
            throws IOException;

    /**
     * Upload multipart avec validation type/taille selon le chemin (vidéo ou image).
     */
    String uploadFile(MultipartFile file, String objectKey) throws IOException;

    void deleteFile(String objectKey) throws IOException;

    /**
     * URL de téléchargement (presignée sur R2, URL publique en local).
     */
    String generateSignedUrl(String objectKey, int expiryMinutes) throws IOException;
}
