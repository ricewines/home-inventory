package io.github.ricewines.inventory.domain;

/** 请求 DTO 集合：上层只传 Input，不直接传 jOOQ 实体。日期统一用 yyyy-MM-dd 字符串。 */
public final class Dtos {
    private Dtos() {}

    public record LoginInput(String username, String password, String deviceId) {}
    public record RegisterInput(String username, String displayName, String password) {}
    public record DeviceLoginInput(String deviceId) {}
    public record TrustDeviceInput(String deviceId, String deviceName) {}
    public record FeedbackInput(String category, String content, String contact) {}

    public record ItemCreate(
        String name, Long categoryId, String brand, String model,
        java.math.BigDecimal qty, String unit, String locationCode,
        java.math.BigDecimal price, String purchaseDate, String expiryDate, String warrantyDate,
        Integer useYears, java.math.BigDecimal lowStock, java.math.BigDecimal targetStock,
        String barcode, String note
    ) {}

    public record ItemPatch(
        String name, Long categoryId, String brand, String model,
        java.math.BigDecimal qty, String unit, String locationCode,
        java.math.BigDecimal price, String purchaseDate, String expiryDate, String warrantyDate,
        Integer useYears, java.math.BigDecimal lowStock, java.math.BigDecimal targetStock,
        String barcode, String note, String status
    ) {}

    /** 物品分页查询条件：Service 只组装本 POJO，jOOQ 条件由 Repository 内部翻译。 */
    public record ItemQuery(String keyword, Long categoryId, String locationCode, String status) {}

    public record StockInput(String txnType, java.math.BigDecimal delta,
                             java.math.BigDecimal qtyAfter, String note, String bizDate) {}

    public record PurchaseInput(Long itemId, java.math.BigDecimal qty,
                                java.math.BigDecimal unitPrice, String note, String bizDate) {}

    public record LocationCreate(String parentCode, String name) {}

    public record AlertDaysInput(Integer days) {}

    public record ForecastHandleInput(String action) {}

    public record ExpiryHandleInput(String action, java.math.BigDecimal qty, String bizDate) {}

    public record RenameInput(String name) {}
}
