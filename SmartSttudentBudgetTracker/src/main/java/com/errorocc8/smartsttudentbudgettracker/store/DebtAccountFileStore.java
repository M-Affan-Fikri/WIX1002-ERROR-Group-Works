package com.errorocc8.smartsttudentbudgettracker.store;

import com.errorocc8.smartsttudentbudgettracker.model.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;

/** Versioned TXT persistence for debt account snapshots. */
public final class DebtAccountFileStore {
    private static final String HEADER="PENNY_WISE|1|DEBT_ACCOUNTS";
    private final Path file;
    public DebtAccountFileStore(Path file){this.file=file;}
    public boolean exists(){return Files.exists(file);}
    public DebtAccount[] load() throws IOException {
        if(!exists()) throw new IOException("Debt account file is missing: "+file);
        String[] lines=Files.readString(file,StandardCharsets.UTF_8).split("\\R",-1);
        if(lines.length==0||!HEADER.equals(lines[0])) throw new IOException("Debt account header or version is invalid.");
        DebtAccount[] result=new DebtAccount[Math.max(8,lines.length)]; int count=0;
        try { for(int i=1;i<lines.length;i++) { if(lines[i].isEmpty()) continue; String[] f=TransactionFileStore.splitEscaped(lines[i]);
            if(f.length!=11||!"DEBT".equals(f[0])) throw new IllegalArgumentException("Invalid debt row.");
            result[count++]=new DebtAccount(f[1],DebtCategory.valueOf(f[2]),f[3],nil(f[4]),DebtAccountStatus.valueOf(f[5]),
                    money(f[6]),money(f[7]),nil(f[8]),LocalDate.parse(f[9]),LocalDate.parse(f[10]));
        }} catch(RuntimeException ex){throw new IOException("Debt account data is invalid.",ex);}
        return java.util.Arrays.copyOf(result,count);
    }
    public void save(DebtAccount[] accounts) throws IOException {
        String[] lines=new String[accounts.length+1]; lines[0]=HEADER;
        for(int i=0;i<accounts.length;i++){DebtAccount a=accounts[i]; lines[i+1]="DEBT|"+e(a.id())+"|"+a.category()+"|"+e(a.accountName())+"|"+n(a.notes())+"|"+a.status()+"|"+n(a.baselineOutstanding())+"|"+n(a.currentOutstanding())+"|"+n(a.balanceContext())+"|"+a.createdDate()+"|"+a.lastUpdatedDate();}
        Files.createDirectories(file.toAbsolutePath().getParent()); Path tmp=file.resolveSibling(file.getFileName()+".tmp");
        Files.writeString(tmp,String.join(System.lineSeparator(),lines)+System.lineSeparator(),StandardCharsets.UTF_8);
        try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
    }
    private static String e(String s){return TransactionFileStore.escapeField(s);} private static String n(String s){return s==null?"\\N":e(s);}
    private static String n(BigDecimal v){return v==null?"\\N":v.toPlainString();} private static String nil(String s){return "\\N".equals(s)?null:s;}
    private static BigDecimal money(String s){return "\\N".equals(s)?null:new BigDecimal(s);}
}
