package com.plateforme.marketplace.service;

import com.plateforme.marketplace.dto.ContentPostRequest;
import com.plateforme.marketplace.dto.ContentPostResponse;
import com.plateforme.marketplace.dto.MinimalUserDto;
import com.plateforme.marketplace.entity.ContentPost;
import com.plateforme.marketplace.repository.ContentPostRepository;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.entity.User;
import com.plateforme.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class ContentPostService {

    private static final Pattern EXTERNAL_REF_PATTERN = Pattern.compile("^MCT-[A-Z0-9]{4}$");

    private final ContentPostRepository contentPostRepository;
    private final UserRepository userRepository;

    @Transactional
    public ContentPostResponse createPost(UUID creatorId, ContentPostRequest req) {
        User creator = userRepository.findByIdAndDeletedAtIsNull(creatorId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND",
                        "Utilisateur introuvable : " + creatorId));

        List<String> tools = req.toolsUsed() != null ? req.toolsUsed() : List.of();
        if (tools.size() > 10) {
            throw new BusinessException("TOOLS_USED_LIMIT", "Maximum 10 outils autorisés");
        }

        String externalRef = req.externalRef();
        if (externalRef != null && !externalRef.isBlank()) {
            if (!EXTERNAL_REF_PATTERN.matcher(externalRef.trim()).matches()) {
                throw new BusinessException("INVALID_EXTERNAL_REF",
                        "externalRef doit respecter le format MCT-XXXX");
            }
        }

        ContentPost post = new ContentPost();
        post.setCreator(creator);
        post.setTitle(req.title());
        post.setGenre(req.genre());
        post.setMediaUrl(req.mediaUrl());
        post.setThumbnailUrl(req.thumbnailUrl());
        post.setDescription(req.description());
        post.setPriceInfo(req.priceInfo());
        post.setToolsUsed(new ArrayList<>(tools));
        post.setExternalRef(externalRef != null ? externalRef.trim() : null);
        post.setIsPublic(Boolean.TRUE.equals(req.isPublic()));

        post = contentPostRepository.save(post);

        long portfolioCount = contentPostRepository.countByCreator_Id(creatorId);
        return toResponse(post, portfolioCount);
    }

    @Transactional(readOnly = true)
    public Page<ContentPostResponse> getMyPosts(UUID creatorId, Pageable pageable) {
        long portfolioCount = contentPostRepository.countByCreator_Id(creatorId);
        return contentPostRepository.findByCreator_IdOrderByCreatedAtDesc(creatorId, pageable)
                .map(p -> toResponse(p, portfolioCount));
    }

    @Transactional
    public void deletePost(UUID creatorId, UUID postId) {
        ContentPost post = contentPostRepository.findById(postId)
                .orElseThrow(() -> new BusinessException("CONTENT_POST_NOT_FOUND",
                        "Contenu introuvable : " + postId));

        UUID ownerId = post.getCreator() != null ? post.getCreator().getId() : null;
        if (!Objects.equals(ownerId, creatorId)) {
            throw new AccessDeniedException("Ce contenu n'appartient pas à l'utilisateur courant");
        }

        post.setDeletedAt(LocalDateTime.now());
        contentPostRepository.save(post);
        log.info("Contenu soft-delete id={} par créateur={}", postId, creatorId);
    }

    @Transactional(readOnly = true)
    public Page<ContentPostResponse> getPublicPosts(String genre, String keyword, Pageable pageable) {
        String q = keyword != null && !keyword.isBlank() ? keyword.trim() : null;
        String g = genre != null && !genre.isBlank() ? genre.trim() : null;

        return contentPostRepository.findPublicFiltered(g, q, pageable)
                .map(p -> {
                    UUID cid = p.getCreator().getId();
                    long portfolioCount = contentPostRepository.countByCreator_Id(cid);
                    return toResponse(p, portfolioCount);
                });
    }

    public ContentPostResponse toResponse(ContentPost post, long portfolioCount) {
        User creator = post.getCreator();
        MinimalUserDto minimal = new MinimalUserDto(
                creator.getId(),
                creator.getFullName(),
                creator.getAvatarUrl()
        );
        List<String> tools = post.getToolsUsed() != null ? post.getToolsUsed() : List.of();

        return new ContentPostResponse(
                post.getId(),
                post.getTitle(),
                post.getGenre(),
                post.getMediaUrl(),
                post.getThumbnailUrl(),
                post.getDescription(),
                post.getPriceInfo(),
                tools,
                post.getExternalRef(),
                Boolean.TRUE.equals(post.getIsPublic()),
                post.getViews() != null ? post.getViews() : 0,
                post.getLikes() != null ? post.getLikes() : 0,
                portfolioCount,
                post.getCreatedAt(),
                minimal
        );
    }
}
