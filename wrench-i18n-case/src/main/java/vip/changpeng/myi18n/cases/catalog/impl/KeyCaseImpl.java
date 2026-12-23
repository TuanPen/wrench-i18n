package vip.changpeng.myi18n.cases.catalog.impl;

import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vip.changpeng.myi18n.api.dto.admin.KeyResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.KeySaveRequestDTO;
import vip.changpeng.myi18n.api.dto.admin.TranslationDTO;
import vip.changpeng.myi18n.api.dto.admin.TranslationResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.TranslationUpsertRequestDTO;
import vip.changpeng.myi18n.cases.catalog.IKeyCase;
import vip.changpeng.myi18n.domain.catalog.model.aggregate.KeyAggregate;
import vip.changpeng.myi18n.domain.catalog.model.entity.KeyValidateCommandEntity;
import vip.changpeng.myi18n.domain.catalog.model.entity.TranslationEntity;
import vip.changpeng.myi18n.domain.catalog.model.valobj.TranslationFormatEnumVO;
import vip.changpeng.myi18n.domain.catalog.model.valobj.TranslationSourceEnumVO;
import vip.changpeng.myi18n.domain.catalog.service.IKeyService;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class KeyCaseImpl implements IKeyCase {

    @Resource
    private IKeyService keyService;

    @Override
    public List<KeyResponseDTO> list(String namespace) {
        return keyService.list(namespace).stream().map(this::toResponse).toList();
    }

    @Override
    public KeyResponseDTO get(Long id) {
        return toResponse(keyService.get(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public KeyResponseDTO save(KeySaveRequestDTO request, String operator) {
        List<TranslationEntity> translations = null;
        if (request.getTranslations() != null) {
            translations = new ArrayList<>();
            for (TranslationDTO dto : request.getTranslations()) {
                translations.add(toTranslation(dto));
            }
        }
        KeyValidateCommandEntity command = KeyValidateCommandEntity.builder()
                .id(request.getId())
                .namespace(request.getNamespace())
                .module(request.getModule())
                .name(request.getName())
                .keyType(request.getKeyType())
                .description(request.getDescription())
                .context(request.getContext())
                .legacyKeys(request.getLegacyKeys())
                .maxLength(request.getMaxLength())
                .translations(translations)
                .operator(operator)
                .build();
        return toResponse(keyService.save(command));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public KeyResponseDTO upsertTranslation(Long keyId, String locale, TranslationUpsertRequestDTO request, String operator) {
        TranslationEntity translation = TranslationEntity.builder()
                .locale(locale)
                .value(request.getValue())
                .format(parseFormat(request.getFormat()))
                .source(parseSource(request.getSource()))
                .build();
        return toResponse(keyService.upsertTranslation(keyId, translation, operator));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public KeyResponseDTO review(Long keyId, String locale, String operator) {
        return toResponse(keyService.review(keyId, locale, operator));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public KeyResponseDTO deprecate(Long keyId, String operator) {
        return toResponse(keyService.deprecate(keyId, operator));
    }

    private TranslationEntity toTranslation(TranslationDTO dto) {
        return TranslationEntity.builder()
                .locale(dto.getLocale())
                .value(dto.getValue())
                .format(parseFormat(dto.getFormat()))
                .source(parseSource(dto.getSource()))
                .build();
    }

    private KeyResponseDTO toResponse(KeyAggregate aggregate) {
        List<TranslationResponseDTO> translations = new ArrayList<>();
        if (aggregate.getTranslations() != null) {
            for (TranslationEntity t : aggregate.getTranslations()) {
                translations.add(TranslationResponseDTO.builder()
                        .locale(t.getLocale())
                        .value(t.getValue())
                        .format(t.getFormat() == null ? null : t.getFormat().name())
                        .status(t.getStatus() == null ? null : t.getStatus().name())
                        .source(t.getSource() == null ? null : t.getSource().name())
                        .updatedBy(t.getUpdatedBy())
                        .updateTime(t.getUpdateTime())
                        .build());
            }
        }
        return KeyResponseDTO.builder()
                .id(aggregate.getId())
                .namespace(aggregate.getNamespace())
                .module(aggregate.getModule())
                .name(aggregate.getName())
                .fullKey(aggregate.getFullKey())
                .legacyKeys(aggregate.getLegacyKeys())
                .keyType(aggregate.getKeyType() == null ? null : aggregate.getKeyType().name())
                .description(aggregate.getDescription())
                .context(aggregate.getContext())
                .placeholderSig(aggregate.getPlaceholderSig())
                .maxLength(aggregate.getMaxLength())
                .lifecycle(aggregate.getLifecycle() == null ? null : aggregate.getLifecycle().name())
                .rowVersion(aggregate.getRowVersion())
                .createdBy(aggregate.getCreatedBy())
                .createTime(aggregate.getCreateTime())
                .updatedBy(aggregate.getUpdatedBy())
                .updateTime(aggregate.getUpdateTime())
                .translations(translations)
                .build();
    }

    private static TranslationFormatEnumVO parseFormat(String raw) {
        if (raw == null || raw.isBlank()) {
            return TranslationFormatEnumVO.PLAIN;
        }
        try {
            return TranslationFormatEnumVO.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "invalid format: " + raw);
        }
    }

    private static TranslationSourceEnumVO parseSource(String raw) {
        if (raw == null || raw.isBlank()) {
            return TranslationSourceEnumVO.HUMAN;
        }
        try {
            return TranslationSourceEnumVO.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "invalid source: " + raw);
        }
    }
}
