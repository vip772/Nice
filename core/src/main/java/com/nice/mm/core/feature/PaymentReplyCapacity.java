package com.nice.mm.core.feature;
import com.nice.mm.core.lifecycle.ResourceBudget;
/** Captured reply plans stay charged until the last executing callback releases its lease. */
public final class PaymentReplyCapacity {
    private static final ResourceBudget BYTES=new ResourceBudget(4L*1024*1024,2L*1024*1024,8);
    private static final ResourceBudget CHAINS=new ResourceBudget(64,32,8);
    private PaymentReplyCapacity(){}
    public static AutoCloseable reserve(long bytes){
        AutoCloseable count=CHAINS.reserve("auto_redpacket",1);
        try {
            AutoCloseable text=BYTES.reserve("auto_redpacket",bytes);
            return ()->{try{text.close();}finally{count.close();}};
        } catch(RuntimeException failure){try{count.close();}catch(Exception ignored){}throw failure;}
    }
}