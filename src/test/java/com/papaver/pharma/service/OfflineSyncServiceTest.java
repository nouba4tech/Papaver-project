package com.papaver.pharma.service;

import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.OfflineSaleRecord;
import com.papaver.pharma.model.PaymentMethod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OfflineSyncServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void cachesCatalogAndEnqueuesOfflineSales() throws Exception {
        OfflineSyncService service = new OfflineSyncService(tempDir, null);

        Medication m1 = new Medication();
        m1.setId(1L);
        m1.setCommercialName("Doliprane 1000 mg");
        m1.setDci("Paracetamol");
        m1.setBarcode("3400930001011");
        m1.setSellingPriceBase(new BigDecimal("1450"));

        Medication m2 = new Medication();
        m2.setId(2L);
        m2.setCommercialName("Coartem 20/120");
        m2.setDci("Artemether + Lumefantrine");
        m2.setBarcode("3400930002018");
        m2.setSellingPriceBase(new BigDecimal("3200"));

        service.cacheCatalog(List.of(m1, m2));

        assertEquals(1, service.searchCachedCatalog("paracetamol").size());
        assertEquals(1, service.searchCachedCatalog("3400930002018").size());

        OfflineSaleRecord record = new OfflineSaleRecord();
        record.setClientTxUuid("uuid-123");
        record.setReceiptNumber("PAP-OFF-001");
        record.setCurrencyCode("XOF");
        record.setPaymentMethod(PaymentMethod.MOBILE_MONEY);
        record.setMobileMoneyOperator("Wave");
        record.setSoldAt(LocalDateTime.now());
        service.enqueueSale(record);

        assertEquals(1, service.getPendingCount());
        assertEquals("PAP-OFF-001", service.loadQueue().get(0).getReceiptNumber());
    }
}
