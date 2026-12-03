package com.errorocc8.smartsttudentbudgettracker.service;

import com.errorocc8.smartsttudentbudgettracker.model.*;
import com.errorocc8.smartsttudentbudgettracker.store.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.function.Supplier;

/** Allocates existing expense evidence to debts without duplicating cash movement or changing principal. */
public final class DebtPaymentAllocationService {
    private final DebtPaymentAllocationStore allocations;private final DebtPaymentAllocationFileStore file;private final DebtAccountStore accounts;private final TransactionStore transactions;private final Supplier<String> idSupplier;private boolean ready;
    public DebtPaymentAllocationService(DebtPaymentAllocationStore allocations,DebtPaymentAllocationFileStore file,DebtAccountStore accounts,TransactionStore transactions,Supplier<String> idSupplier){this.allocations=Objects.requireNonNull(allocations);this.file=Objects.requireNonNull(file);this.accounts=Objects.requireNonNull(accounts);this.transactions=Objects.requireNonNull(transactions);this.idSupplier=Objects.requireNonNull(idSupplier);}
    public void initializeEmpty(boolean confirmed)throws IOException{if(!confirmed)throw new IllegalStateException("Creating allocation data requires confirmation.");if(file.exists())throw new IllegalStateException("Allocation file exists; load it instead.");allocations.replaceAll(new DebtPaymentAllocation[0]);file.save(allocations.getAll());ready=true;}
    public void loadExisting()throws IOException{DebtPaymentAllocation[] loaded=file.load();try{for(var a:loaded){requireExpense(a.transactionId());if(accounts.findById(a.debtAccountId())==null)throw new IllegalArgumentException("Unknown debt account.");}validateTotals(loaded);}catch(RuntimeException ex){throw new IOException("Stored allocations are invalid.",ex);}allocations.replaceAll(loaded);ready=true;}
    public DebtPaymentAllocation[] getAll(){requireReady();return allocations.getAll();}
    public DebtPaymentAllocation add(String transactionId,String accountId,BigDecimal amount)throws IOException{requireReady();Transaction txn=requireExpense(transactionId);DebtAccount account=accounts.findById(accountId);if(account==null||account.status()!=DebtAccountStatus.OPEN)throw new IllegalArgumentException("An open debt account is required.");DebtPaymentAllocation value=new DebtPaymentAllocation(Objects.requireNonNull(idSupplier.get()),transactionId,accountId,amount);DebtPaymentAllocation[] before=allocations.getAll();DebtPaymentAllocation[] proposed=java.util.Arrays.copyOf(before,before.length+1);proposed[before.length]=value;validateTotals(proposed);allocations.add(value);saveOrRollback(before);return value;}
    public boolean delete(String id,boolean confirmed)throws IOException{requireReady();if(!confirmed)throw new IllegalStateException("Allocation deletion requires confirmation.");DebtPaymentAllocation[] before=allocations.getAll();if(!allocations.remove(id))return false;saveOrRollback(before);return true;}
    private Transaction requireExpense(String id){Transaction t=transactions.findById(id);if(t==null||t.getType()!=TransactionType.EXPENSE||t.getRole()!=TransactionRole.STANDARD)throw new IllegalArgumentException("An existing standard Expense transaction is required.");return t;}
    private void validateTotals(DebtPaymentAllocation[] values){for(int i=0;i<values.length;i++){BigDecimal sum=BigDecimal.ZERO;Transaction t=requireExpense(values[i].transactionId());for(DebtPaymentAllocation a:values)if(a.transactionId().equals(values[i].transactionId()))sum=sum.add(a.amount());if(sum.compareTo(t.getAmount())>0)throw new IllegalArgumentException("Allocations cannot exceed the recorded Expense amount.");}}
    private void saveOrRollback(DebtPaymentAllocation[] before)throws IOException{try{file.save(allocations.getAll());}catch(IOException|RuntimeException ex){allocations.replaceAll(before);if(ex instanceof IOException io)throw io;throw ex;}}
    private void requireReady(){if(!ready)throw new IllegalStateException("Load allocations or confirm an empty file first.");}
}
