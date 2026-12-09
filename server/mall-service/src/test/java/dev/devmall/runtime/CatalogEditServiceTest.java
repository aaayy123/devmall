package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.CatalogEditMapper;
import dev.devmall.runtime.mapper.CatalogEditMapper.Audit;
import dev.devmall.runtime.mapper.CatalogEditMapper.Fields;
import dev.devmall.runtime.mapper.CatalogEditMapper.Product;
import dev.devmall.runtime.mapper.CatalogEditMapper.Variant;
import dev.devmall.runtime.service.CatalogEditService.Edit;
import dev.devmall.runtime.service.CatalogEditService.Saved;
import dev.devmall.runtime.service.CatalogEditService.VariantEdit;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.CatalogEditServiceImpl;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class CatalogEditServiceTest {
    private final CatalogEditMapper mapper = mock(CatalogEditMapper.class);
    private final StorePolicy policy = mock(StorePolicy.class);
    private final Ids ids = mock(Ids.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final CatalogEditServiceImpl editor = new CatalogEditServiceImpl(mapper, policy, ids, transaction, transaction);

    @BeforeEach void setup() {
        when(policy.requiredShop()).thenReturn(11L);
        when(transaction.execute(any())).thenAnswer(call ->
            call.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    @Test void rejectsStaleVersionBeforeChangingCatalog() {
        when(mapper.lockProduct(11, 21)).thenReturn(Optional.of(product(0)));
        assertEquals("CATALOG_EDIT_CONFLICT", assertThrows(Fault.class, () -> editor.save(41, 21,
            new Edit(1, 30, null, "旧版本", "简介", List.of(new VariantEdit(null, "加大", 200, 300))))).code);
        verifyNoInteractions(ids);
        verify(mapper, never()).updateProduct(anyLong(), anyLong(), anyLong(), any(), anyLong());
        verify(mapper, never()).record(anyLong(), anyLong(), any());
    }

    @Test void scopesForeignResourcesAndEnforcesPublishedSpecIdentity() {
        assertEquals(404, assertThrows(Fault.class, () -> editor.read(22, 0)).status);
        when(mapper.lockProduct(11, 21)).thenReturn(Optional.of(product(1)));
        assertEquals(404, assertThrows(Fault.class, () -> editor.save(41, 21,
            new Edit(2, 30, null, "原商品", "简介", List.of(new VariantEdit(51L, null, 200, 300))))).status);
        when(mapper.variant(11, 21, 51)).thenReturn(Optional.of(new Variant(51, "标准", 100, 300, true)));
        assertEquals("CATALOG_SPEC_LOCKED", assertThrows(Fault.class, () -> editor.save(41, 21,
            new Edit(2, 30, null, "原商品", "简介", List.of(new VariantEdit(51L, "加大", 200, 300))))).code);
        verify(mapper, never()).updateVariant(anyLong(), anyLong(), any());
    }

    @Test void savesDraftDetailsAndVariantPriceWithOneVersionAndAudit() {
        var replacement = new Variant(51, "宽版", 250, 300, false);
        var fields = new Fields(31, 32L, "新商品", "简介");
        var audit = new Audit(41, 3, true, 1, 100, 250);
        when(mapper.lockProduct(11, 21)).thenReturn(Optional.of(product(0)));
        when(mapper.activeCategory(31)).thenReturn(Optional.of(31L));
        when(mapper.activeBrand(32)).thenReturn(Optional.of(32L));
        when(mapper.variant(11, 21, 51)).thenReturn(Optional.of(new Variant(51, "标准", 100, 300, false)));
        when(mapper.updateVariant(11, 21, replacement)).thenReturn(1);
        when(mapper.minimumPrice(11, 21, false)).thenReturn(Optional.of(250L));
        when(mapper.updateProduct(11, 21, 2, fields, 250)).thenReturn(1);
        when(mapper.record(11, 21, audit)).thenReturn(1);

        assertEquals(new Saved("21", "3"), editor.save(41, 21,
            new Edit(2, 31, 32L, " 新商品 ", "简介", List.of(new VariantEdit(51L, "宽版", 250, 300)))));
        var sequence = inOrder(mapper);
        sequence.verify(mapper).lockProduct(11, 21);
        sequence.verify(mapper).updateVariant(11, 21, replacement);
        sequence.verify(mapper).updateProduct(11, 21, 2, fields, 250);
        sequence.verify(mapper).record(11, 21, audit);
    }

    @Test void insertsTwoDisabledDraftVariantsAndAuditsThemWithAnExistingEdit() {
        var old = new Variant(51, "标准", 100, 300, false);
        var renamed = new Variant(51, "宽版", 100, 300, false);
        var first = new Variant(61, "标准", 80, 300, false);
        var next = new Variant(62, "加大", 200, 300, false);
        var fields = new Fields(30, null, "原商品", "简介");
        var audit = new Audit(41, 3, false, 3, 100, 80);
        when(mapper.lockProduct(11, 21)).thenReturn(Optional.of(product(0)));
        when(mapper.countVariants(11, 21)).thenReturn(28L);
        when(mapper.variant(11, 21, 51)).thenReturn(Optional.of(old));
        when(mapper.updateVariant(11, 21, renamed)).thenReturn(1);
        when(ids.next()).thenReturn(61L, 62L);
        when(mapper.insertDraftVariant(11, 21, first)).thenReturn(1);
        when(mapper.insertDraftVariant(11, 21, next)).thenReturn(1);
        when(mapper.minimumPrice(11, 21, false)).thenReturn(Optional.of(80L));
        when(mapper.updateProduct(11, 21, 2, fields, 80)).thenReturn(1);
        when(mapper.record(11, 21, audit)).thenReturn(1);

        var changes = List.of(new VariantEdit(null, " 标准 ", 80, 300), new VariantEdit(51L, "宽版", 100, 300),
            new VariantEdit(null, "加大", 200, 300));
        assertEquals(new Saved("21", "3"), editor.save(41, 21, new Edit(2, 30, null, "原商品", "简介", changes)));
        var sequence = inOrder(mapper);
        sequence.verify(mapper).lockProduct(11, 21);
        sequence.verify(mapper).countVariants(11, 21);
        sequence.verify(mapper).updateVariant(11, 21, renamed);
        sequence.verify(mapper).countSpec(11, 21, "标准");
        sequence.verify(mapper).insertDraftVariant(11, 21, first);
        sequence.verify(mapper).insertDraftVariant(11, 21, next);
        sequence.verify(mapper).updateProduct(11, 21, 2, fields, 80);
        sequence.verify(mapper).record(11, 21, audit);
    }

    @Test void rejectsMissingSpecBeforeAcquiringTheProductLock() {
        var edit = new Edit(2, 30, null, "原商品", "简介", List.of(new VariantEdit(null, null, 200, 300)));
        assertEquals("INVALID_INPUT", assertThrows(Fault.class, () -> editor.save(41, 21, edit)).code);
        verifyNoInteractions(mapper, ids);
    }

    @Test void rejectsAdditionsToPublishedAndUnlistedProducts() {
        when(mapper.lockProduct(11, 21)).thenReturn(Optional.of(product(1)), Optional.of(product(2)));
        var edit = new Edit(2, 30, null, "原商品", "简介", List.of(new VariantEdit(null, "加大", 200, 300)));
        assertEquals("PRODUCT_NOT_DRAFT", assertThrows(Fault.class, () -> editor.save(41, 21, edit)).code);
        assertEquals("PRODUCT_NOT_DRAFT", assertThrows(Fault.class, () -> editor.save(41, 21, edit)).code);
        verify(mapper, never()).countVariants(11, 21);
        verifyNoInteractions(ids);
    }

    @Test void rejectsAnAdditionOverTheDraftLimitAndRejectsAnExistingSpec() {
        when(mapper.lockProduct(11, 21)).thenReturn(Optional.of(product(0)));
        when(mapper.countVariants(11, 21)).thenReturn(30L, 29L);
        when(mapper.countSpec(11, 21, "加大")).thenReturn(1L);
        var edit = new Edit(2, 30, null, "原商品", "简介", List.of(new VariantEdit(null, " 加大 ", 200, 300)));
        assertEquals("CATALOG_SKU_LIMIT", assertThrows(Fault.class, () -> editor.save(41, 21, edit)).code);
        assertEquals("CATALOG_DUPLICATE_SPEC", assertThrows(Fault.class, () -> editor.save(41, 21, edit)).code);
        verifyNoInteractions(ids);
    }

    @Test void noOpDoesNotCreateAnAuditOrAdvanceVersion() {
        when(mapper.lockProduct(11, 21)).thenReturn(Optional.of(product(1)));
        assertEquals(new Saved("21", "2"), editor.save(41, 21, new Edit(2, 30, null, "原商品", "简介", List.of())));
        verify(mapper, never()).minimumPrice(anyLong(), anyLong(), anyBoolean());
        verify(mapper, never()).record(anyLong(), anyLong(), any());
    }

    @Test void variantPageHasStableCursorAndPreservesStringIdentifiers() {
        when(mapper.read(11, 21)).thenReturn(Optional.of(product(0)));
        when(mapper.page(11, 21, 50, 31)).thenReturn(LongStream.rangeClosed(51, 81)
            .mapToObj(id -> new Variant(id, "规格", 100, 300, false)).toList());
        var view = editor.read(21, 50);
        assertEquals("2", view.version());
        assertEquals(30, view.variants().size());
        assertEquals("80", view.nextSku());
    }

    private static Product product(int status) {
        return new Product(21, 2, status, 30, null, "原商品", "简介", 100);
    }
}
