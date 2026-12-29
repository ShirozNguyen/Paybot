package com.paybot.core;

import com.paybot.core.config.CommentPreservingYamlWriter;
import com.paybot.core.config.ConfigValueResolver;
import com.paybot.core.database.SqlIdentifierValidator;
import com.paybot.core.gui.PaybotMenuSpec;
import com.paybot.core.payment.CardSignatureValidator;
import com.paybot.core.payment.OrderStatusNormalizer;
import com.paybot.core.security.PlayerCooldownService;
import com.paybot.core.security.SensitiveLogMasker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PaybotCoreVerificationTest {

    @Test
    void cardSignatureValidatorMustFailClosed() {
        String key = "secret_partner_key";
        String code = "1234567890123";
        String serial = "1000999888777";
        String valid = CardSignatureValidator.computeSignature(key, code, serial);

        assertTrue(CardSignatureValidator.verifyFailClosed(key, code, serial, valid));
        assertTrue(CardSignatureValidator.verifyFailClosed(key, code, serial, valid.toUpperCase()));

        // Fail-closed cases: empty key, missing sign, wrong sign
        assertFalse(CardSignatureValidator.verifyFailClosed("", code, serial, valid));
        assertFalse(CardSignatureValidator.verifyFailClosed(null, code, serial, valid));
        assertFalse(CardSignatureValidator.verifyFailClosed(key, code, serial, ""));
        assertFalse(CardSignatureValidator.verifyFailClosed(key, code, serial, null));
        assertFalse(CardSignatureValidator.verifyFailClosed(key, code, serial, "deadbeef"));
    }

    @Test
    void orderStatusNormalizerSeparatesUnpaidProcessingAndApprovable() {
        assertEquals(OrderStatusNormalizer.NormalizedStatus.PENDING_APPROVAL,
                OrderStatusNormalizer.normalizeCardStatus("1"));
        assertTrue(OrderStatusNormalizer.isApprovable(false, "1"));

        assertEquals(OrderStatusNormalizer.NormalizedStatus.PROCESSING,
                OrderStatusNormalizer.normalizeCardStatus("99"));
        assertFalse(OrderStatusNormalizer.isApprovable(false, "99"));

        assertEquals(OrderStatusNormalizer.NormalizedStatus.UNPAID,
                OrderStatusNormalizer.normalizeBankStatus("BANK_PENDING"));
        assertFalse(OrderStatusNormalizer.isApprovable(true, "BANK_PENDING"));

        assertEquals(OrderStatusNormalizer.NormalizedStatus.PENDING_APPROVAL,
                OrderStatusNormalizer.normalizeBankStatus("BANK_PAID"));
        assertTrue(OrderStatusNormalizer.isApprovable(true, "BANK_PAID"));

        assertTrue(OrderStatusNormalizer.matchesFilter("ALL", true, "BANK_APPROVED"));
        assertTrue(OrderStatusNormalizer.matchesFilter("SUCCESS", false, "CARD_APPROVED"));
    }

    @Test
    void yamlWriterInsertsNewKeysPreservesCommentsAndResetsSectionDepth(@TempDir Path tempDir) throws Exception {
        Path cfg = tempDir.resolve("config.yml");
        String initial = "# Cấu hình Paybot tiếng Việt\n"
                + "sepay:\n"
                + "  enabled: false\n"
                + "card:\n"
                + "  enabled: false\n";
        Files.write(cfg, initial.getBytes(StandardCharsets.UTF_8));

        // Update card.enabled must NOT modify sepay.enabled
        assertTrue(CommentPreservingYamlWriter.setKey(cfg, "card.enabled", true));
        // Insert brand new nested key under sepay
        assertTrue(CommentPreservingYamlWriter.setKey(cfg, "sepay.account-number", "0123456789"));
        // Insert brand new top-level section
        assertTrue(CommentPreservingYamlWriter.setKey(cfg, "gui.title-bank", "§6§lNạp Ngân Hàng"));

        String content = new String(Files.readAllBytes(cfg), StandardCharsets.UTF_8);
        assertTrue(content.contains("# Cấu hình Paybot tiếng Việt"));
        assertTrue(content.contains("sepay:\n  enabled: false") || content.contains("sepay:\r\n  enabled: false"));
        assertTrue(content.contains("account-number: \"0123456789\""));
        assertTrue(content.contains("card:\n  enabled: true") || content.contains("card:\r\n  enabled: true"));
        assertTrue(content.contains("title-bank: \"§6§lNạp Ngân Hàng\""));
    }

    @Test
    void playerCooldownSupportsZeroDisable() {
        PlayerCooldownService svc = new PlayerCooldownService();
        UUID player = UUID.randomUUID();

        svc.setQrMapSeconds(15);
        svc.markQrUsed(player);
        assertTrue(svc.getQrRemainingSeconds(player) > 0);

        svc.setQrMapSeconds(0);
        assertEquals(0, svc.getQrMapSeconds());
        assertEquals(0L, svc.getQrRemainingSeconds(player));
    }

    @Test
    void sensitiveLogMaskerPreservesEpochTimestampsAndRedactsSecrets() {
        String logLine = "Order 1735200000123 created with api-token=abcSecret123456 and key=spsk_live_1234567890abcd";
        String masked = SensitiveLogMasker.mask(logLine);

        assertTrue(masked.contains("1735200000123"), "Epoch timestamp must not be swallowed");
        assertFalse(masked.contains("abcSecret123456"));
        assertFalse(masked.contains("spsk_live_1234567890abcd"));
    }

    @Test
    void menuSpecHasNineDenomsAndCanonicalTelcos() {
        assertEquals(9, PaybotMenuSpec.ALL_DENOMINATIONS.size());
        assertTrue(PaybotMenuSpec.ALL_DENOMINATIONS.contains(30_000));
        assertTrue(PaybotMenuSpec.ALL_DENOMINATIONS.contains(300_000));
        assertEquals("Viettel", PaybotMenuSpec.normalizeTelcoKey("VIETTEL"));
        assertEquals("Vietnamobile", PaybotMenuSpec.normalizeTelcoKey("VIETNAMOBILE"));
        assertTrue(SqlIdentifierValidator.isValid("paybot_prod_01"));
        assertFalse(SqlIdentifierValidator.isValid("paybot; DROP TABLE users;--"));
    }

    @Test
    void cardCallbackNoticeGateRequiresExplicitOk() {
        assertTrue(com.paybot.core.payment.CardCallbackNoticeGate.isAcknowledged("Ok"));
        assertTrue(com.paybot.core.payment.CardCallbackNoticeGate.isAcknowledged("  ok  "));
        assertFalse(com.paybot.core.payment.CardCallbackNoticeGate.isAcknowledged("yes"));
        assertFalse(com.paybot.core.payment.CardCallbackNoticeGate.isAcknowledged(""));
        assertTrue(com.paybot.core.payment.CardCallbackNoticeGate.isCancelled("huy"));
        assertTrue(com.paybot.core.payment.CardCallbackNoticeGate.isCancelled("cancel"));
        assertTrue(com.paybot.core.payment.CardCallbackNoticeGate.SAMPLE_BYPASS_CALLBACK_URL.startsWith("https://modrinth.com/plugin/paybot/"));
    }

    @Test
    void customCardEndpointResolverSupportsCustomDomainsAndBlocksSsrf() {
        assertEquals("https://thesieure.com/chargingws/v2",
                com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("thesieure.com"));
        assertEquals("https://mycard.vn/chargingws/v2",
                com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("mycard.vn"));
        assertEquals("https://custom.doithe.vn/api/v2/card",
                com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("https://custom.doithe.vn/api/v2/card"));

        // SSRF / invalid blocks
        assertNull(com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("http://localhost:8080/api"));
        assertNull(com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("http://127.0.0.1/chargingws/v2"));
        assertNull(com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("http://192.168.1.10/api"));
        assertNull(com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("file:///etc/passwd"));
        assertNull(com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint("not-a-domain"));
    }

    @Test
    void yamlWriterPreservesPartnerIdWhenSettingPartnerKeyAndHandlesInlineEmptyMaps(@TempDir Path tempDir) throws Exception {
        Path cfg = tempDir.resolve("config.yml");
        String initial = "\uFEFF# Paybot config\r\n"
                + "card: {}\r\n"
                + "card-api:\r\n"
                + "  site: 'thesieure.com'\r\n"
                + "  partner-id: ''\r\n"
                + "  partner-key: ''\r\n"
                + "  configured: false\r\n";
        Files.write(cfg, initial.getBytes(StandardCharsets.UTF_8));

        Map<String, Object> idBatch = new LinkedHashMap<>();
        idBatch.put("card.partner-id", "60164972110");
        idBatch.put("card-api.partner-id", "60164972110");
        idBatch.put("card.configured", true);
        idBatch.put("card-api.configured", true);
        assertTrue(CommentPreservingYamlWriter.setKeys(cfg, idBatch));

        Map<String, Object> keyBatch = new LinkedHashMap<>();
        keyBatch.put("card.partner-key", "fc4secret999");
        keyBatch.put("card-api.partner-key", "fc4secret999");
        keyBatch.put("card.configured", true);
        keyBatch.put("card-api.configured", true);
        assertTrue(CommentPreservingYamlWriter.setKeys(cfg, keyBatch));

        String content = new String(Files.readAllBytes(cfg), StandardCharsets.UTF_8);
        assertFalse(content.contains("card: {}"), "Inline empty map must be expanded into block section");
        assertTrue(content.contains("card:\r\n"));
        assertTrue(content.contains("  partner-id: \"60164972110\""));
        assertTrue(content.contains("  partner-key: \"fc4secret999\""));
        assertTrue(content.contains("  configured: true"));
    }

    @Test
    void configValueResolverHandlesEmptyFallbacksAndShortSecrets() {
        assertEquals("60164972110", ConfigValueResolver.resolveCardPartnerId("", "60164972110", ""));
        assertEquals("60164972110", ConfigValueResolver.resolveCardPartnerId("(Chưa đặt)", "60164972110", ""));
        assertEquals("thesieure.com", ConfigValueResolver.resolveCardSite("", "", "thesieure.com", "fallback.com"));
        assertEquals("••••••", ConfigValueResolver.maskSecret("abc12", 3, 0, ConfigValueResolver.UNSET_LABEL));
        assertEquals("fc4••••••", ConfigValueResolver.maskSecret("fc4secret999", 3, 0, ConfigValueResolver.UNSET_LABEL));
        assertEquals(ConfigValueResolver.UNSET_LABEL, ConfigValueResolver.maskSecret("", 3, 0, ConfigValueResolver.UNSET_LABEL));
    }

    @Test
    void yamlWriterUpdatesListsWhilePreservingComments(@TempDir Path tempDir) throws Exception {
        Path cfg = tempDir.resolve("config.yml");
        String initial = "# Important header comment\n"
                + "custom-lore:\n"
                + "  enabled: false\n"
                + "  telco:\n"
                + "    'Viettel':\n"
                + "      - \"Old line 1\"\n"
                + "      - \"Old line 2\"\n"
                + "    'Mobifone':\n"
                + "      - \"Keep mobifone\"\n";
        Files.write(cfg, initial.getBytes(StandardCharsets.UTF_8));

        Map<String, Object> updates = new LinkedHashMap<>();
        updates.put("custom-lore.enabled", true);
        updates.put("custom-lore.telco.Viettel", java.util.Arrays.asList("&cLine A", "&aLine B"));
        assertTrue(CommentPreservingYamlWriter.setKeys(cfg, updates));

        String content = new String(Files.readAllBytes(cfg), StandardCharsets.UTF_8);
        assertTrue(content.contains("# Important header comment"));
        assertTrue(content.contains("enabled: true"));
        assertTrue(content.contains("- \"&cLine A\""));
        assertTrue(content.contains("- \"&aLine B\""));
        assertFalse(content.contains("Old line 1"));
        assertTrue(content.contains("- \"Keep mobifone\""));
    }
}
