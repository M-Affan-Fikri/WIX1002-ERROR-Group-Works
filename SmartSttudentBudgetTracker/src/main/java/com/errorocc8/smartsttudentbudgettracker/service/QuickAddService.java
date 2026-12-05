package com.errorocc8.smartsttudentbudgettracker.service;

import com.errorocc8.smartsttudentbudgettracker.model.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Applies a reviewed preview through standard transaction validation only after explicit confirmation. */
public final class QuickAddService {
    public Transaction confirm(QuickAddPreview preview,TransactionType correctedType,String correctedCategoryId,
            String correctedDescription,BigDecimal correctedAmount,boolean userConfirmed,
            TransactionService transactions,LocalDate today)throws IOException{
        if(!userConfirmed)throw new IllegalStateException("Quick-Add requires explicit confirmation.");
        if(preview==null||!preview.ready())throw new IllegalArgumentException("A complete preview is required.");
        return transactions.add(preview.date(),correctedDescription,correctedAmount,correctedType,
                correctedCategoryId,null,null,today);
    }
}
