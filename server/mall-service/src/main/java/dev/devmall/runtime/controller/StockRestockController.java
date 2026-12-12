package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.StockRestockService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.regex.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/operations")
@PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
public class StockRestockController {
    private static final String INVENTORY = "/products/{product}/inventory";
    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);
    private static final Pattern FORMULA_PREFIX = Pattern.compile("^[\\p{Z}\\p{C}\\s]*[=+@＝＋－＠-]");

    public record RestockRequest(@NotNull @Min(1) @Max(StockRestockService.MAX_QUANTITY) Long quantity,
            @NotBlank @Size(min = 2, max = StockRestockService.MAX_REASON_LENGTH) String reason) {}

    public record AdjustmentRequest(
            @NotNull @Min(-StockRestockService.MAX_QUANTITY) @Max(StockRestockService.MAX_QUANTITY) Long quantity,
            @NotNull @Min(0) @Max(StockRestockService.MAX_CAPACITY) Long availableBefore,
            @NotBlank @Size(min = 2, max = StockRestockService.MAX_REASON_LENGTH) String reason) {}

    private final StockRestockService stock;
    private final RateLimitService limits;

    public StockRestockController(StockRestockService stock, RateLimitService limits) {
        this.stock = stock;
        this.limits = limits;
    }

    @GetMapping("/inventory/low-stock")
    public ResponseEntity<StockRestockService.LowStockPage> lowStock(@AuthenticationPrincipal Jwt jwt,
            @RequestParam long threshold, @RequestParam(required = false) String afterSku) {
        limits.hit("stock-restock-read", jwt.getSubject(), 120, 60);
        var page = stock.lowStock(threshold, afterSku == null ? 0L : Ids.read(afterSku));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @GetMapping(INVENTORY)
    public ResponseEntity<StockRestockService.Inventory> inventory(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @RequestParam(required = false) String afterSku,
            @RequestParam(required = false) String skuId) {
        limits.hit("stock-restock-read", jwt.getSubject(), 120, 60);
        if (afterSku != null && skuId != null) throw Fault.bad("INVALID_INPUT");
        var page = stock.inventory(Ids.read(product), afterSku == null ? 0L : Ids.read(afterSku),
            skuId == null ? null : Ids.read(skuId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @GetMapping(INVENTORY + "/{sku}/restocks")
    public ResponseEntity<StockRestockService.History> history(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @PathVariable String sku, @RequestParam(required = false) String before) {
        limits.hit("stock-restock-read", jwt.getSubject(), 120, 60);
        var page = stock.history(Ids.read(product), Ids.read(sku), before == null ? null : Ids.read(before));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @GetMapping(INVENTORY + "/{sku}/adjustments")
    public ResponseEntity<StockRestockService.AdjustmentHistory> adjustments(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @PathVariable String sku, @RequestParam(required = false) String before) {
        limits.hit("stock-restock-read", jwt.getSubject(), 120, 60);
        var page = stock.adjustmentHistory(Ids.read(product), Ids.read(sku), before == null ? null : Ids.read(before));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @GetMapping(INVENTORY + "/{sku}/restocks/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @PathVariable String product,
            @PathVariable String sku) {
        long skuId = Ids.read(sku);
        limits.hit("stock-restock-export", jwt.getSubject(), 10, 60);
        var content = new StringBuilder("\uFEFF流水号,操作人编号,补货时间 UTC,补货数量,补货原因\r\n");
        for (var entry : stock.exportHistory(Ids.read(product), skuId)) {
            auditColumns(content, entry.id(), entry.actorId(), entry.createdAt()).append(entry.quantity()).append(',')
                .append(csvText(entry.reason())).append("\r\n");
        }
        return csvAttachment("restocks-" + skuId + ".csv", content);
    }

    @GetMapping(INVENTORY + "/{sku}/adjustments/export")
    public ResponseEntity<byte[]> exportAdjustments(@AuthenticationPrincipal Jwt jwt, @PathVariable String product,
            @PathVariable String sku) {
        long skuId = Ids.read(sku);
        limits.hit("stock-restock-export", jwt.getSubject(), 10, 60);
        var content = new StringBuilder("\uFEFF流水号,操作人编号,盘点时间 UTC,盘点差异,调整前可售,调整后可售,盘点原因\r\n");
        for (var entry : stock.exportAdjustments(Ids.read(product), skuId)) {
            auditColumns(content, entry.id(), entry.actorId(), entry.createdAt()).append(entry.quantity()).append(',')
                .append(csvBalance(entry.availableBefore())).append(',').append(csvBalance(entry.availableAfter())).append(',')
                .append(csvText(entry.reason())).append("\r\n");
        }
        return csvAttachment("adjustments-" + skuId + ".csv", content);
    }

    private static StringBuilder auditColumns(StringBuilder content, String id, String actor, long timestamp) {
        return content.append(csvText("'" + id)).append(',').append(csvText("'" + actor)).append(',')
            .append(Instant.ofEpochMilli(timestamp)).append(',');
    }

    private static ResponseEntity<byte[]> csvAttachment(String filename, StringBuilder content) {
        var attachment = ContentDisposition.attachment().filename(filename).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(CSV)
            .header(HttpHeaders.CONTENT_DISPOSITION, attachment.toString())
            .body(content.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String csvBalance(long quantity) {
        // A spreadsheet may round numbers beyond 15 significant digits.
        return quantity >= 1_000_000_000_000_000L ? csvText("'" + quantity) : Long.toString(quantity);
    }

    private static String csvText(String text) {
        String safe = FORMULA_PREFIX.matcher(text).find() ? "'" + text : text;
        return '"' + safe.replace("\"", "\"\"") + '"';
    }

    @PostMapping(INVENTORY + "/{sku}/restocks")
    public ResponseEntity<StockRestockService.Entry> restock(@AuthenticationPrincipal Jwt jwt, @PathVariable String product,
            @PathVariable String sku, @Valid @RequestBody RestockRequest input, @RequestHeader("Idempotency-Key") String key,
            @RequestHeader("X-Request-Nonce") String nonce, @RequestHeader("X-Request-Time") long time, HttpServletRequest request) {
        validateWrite(jwt, key, nonce, time, request);
        var entry = stock.restock(Ids.user(jwt), Ids.read(product), Ids.read(sku), key, nonce, input.quantity(), input.reason());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(entry);
    }

    @PostMapping(INVENTORY + "/{sku}/adjustments")
    public ResponseEntity<StockRestockService.AdjustmentEntry> adjust(@AuthenticationPrincipal Jwt jwt, @PathVariable String product,
            @PathVariable String sku, @Valid @RequestBody AdjustmentRequest input, @RequestHeader("Idempotency-Key") String key,
            @RequestHeader("X-Request-Nonce") String nonce, @RequestHeader("X-Request-Time") long time, HttpServletRequest request) {
        validateWrite(jwt, key, nonce, time, request);
        var entry = stock.adjust(Ids.user(jwt), Ids.read(product), Ids.read(sku), key, nonce,
            input.quantity(), input.availableBefore(), input.reason());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(entry);
    }

    private void validateWrite(Jwt jwt, String key, String nonce, long time, HttpServletRequest request) {
        long now = System.currentTimeMillis();
        if (!key.matches("[a-zA-Z0-9_-]{16,80}") || !nonce.matches("[a-zA-Z0-9_-]{16,80}")
                || time < now - 300_000 || time > now + 30_000) {
            throw Fault.bad("INVALID_REQUEST_META");
        }
        limits.hit("stock-restock-ip", request.getRemoteAddr(), 60, 60);
        limits.hit("stock-restock-actor", jwt.getSubject(), 30, 60);
    }
}
