package com.errorocc8.smartsttudentbudgettracker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.errorocc8.smartsttudentbudgettracker.model.*;
import com.errorocc8.smartsttudentbudgettracker.store.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DebtPaymentAllocationServiceTest {
    @TempDir Path directory;
    @Test void splitsRecordedExpenseAcrossAccountsWithoutChangingDebtOrTransaction() throws Exception {
        var txns=new TransactionStore();var expense=new Transaction("TXN-0001",LocalDate.of(2026,12,3),"Debt payment",new BigDecimal("100"),TransactionType.EXPENSE,"STD-EXPENSE-OTHER",null,null);txns.add(expense);
        var accounts=new DebtAccountStore();var debt=new DebtAccount("D1",DebtCategory.PERSONAL_LOAN,"Loan",null,DebtAccountStatus.OPEN,null,null,null,LocalDate.of(2026,12,1),LocalDate.of(2026,12,1));accounts.add(debt);
        var file=new DebtPaymentAllocationFileStore(directory.resolve("allocations.txt"));var store=new DebtPaymentAllocationStore();var next=new AtomicInteger(1);var service=new DebtPaymentAllocationService(store,file,accounts,txns,()->"A"+next.getAndIncrement());service.initializeEmpty(true);
        service.add(expense.getId(),debt.id(),new BigDecimal("60"));service.add(expense.getId(),debt.id(),new BigDecimal("40"));
        assertThrows(IllegalArgumentException.class,()->service.add(expense.getId(),debt.id(),BigDecimal.ONE));
        assertEquals(2,file.load().length);assertEquals(new BigDecimal("100.00"),txns.findById(expense.getId()).getAmount());assertEquals(2,service.getAll().length);
    }
    @Test void optionalInstallmentLinkMustMatchAccountAndCannotExceedInstallmentAmount() throws Exception {
        var txns=new TransactionStore();var expense=new Transaction("TXN-0010",LocalDate.of(2026,12,3),"Installment payment",new BigDecimal("20"),TransactionType.EXPENSE,"STD-EXPENSE-OTHER",null,null);txns.add(expense);
        var accounts=new DebtAccountStore();var debt=new DebtAccount("BNPL-1",DebtCategory.PAYLATER_BNPL,"Provider",null,DebtAccountStatus.OPEN,null,null,null,LocalDate.of(2026,12,1),LocalDate.of(2026,12,1));accounts.add(debt);
        var installments=new PayLaterInstallmentStore();installments.add(new PayLaterInstallment("I1",debt.id(),new BigDecimal("10"),LocalDate.of(2026,12,20),new BigDecimal("10"),LocalDate.of(2026,12,3),"verified"));
        var file=new DebtPaymentAllocationFileStore(directory.resolve("linked-allocations.txt"));var store=new DebtPaymentAllocationStore();var n=new AtomicInteger();var service=new DebtPaymentAllocationService(store,file,accounts,txns,installments,()->"L"+n.incrementAndGet());service.initializeEmpty(true);
        service.add(expense.getId(),debt.id(),"I1",new BigDecimal("7"));
        assertThrows(IllegalArgumentException.class,()->service.add(expense.getId(),debt.id(),"I1",new BigDecimal("4")));
        var loaded=file.load()[0];assertEquals("I1",loaded.installmentId());assertEquals(new BigDecimal("10.00"),installments.find("I1").outstandingAmount());
    }
}
