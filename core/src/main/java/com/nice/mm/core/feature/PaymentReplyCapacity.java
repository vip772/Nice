package com.nice.mm.core.feature;
import com.nice.mm.core.lifecycle.ResourceBudget;
/** Captured reply plans stay charged until the last executing callback releases its lease. */
public final class PaymentReplyCapacity {
    private static final ResourceBudget BYTES=new ResourceBudget(4L*1024*1024,2L*1024*1024,8);
    private static final ResourceBudget CHAINS=new ResourceBudget(64,32,8);
    private PaymentReplyCapacity(){}
    public static AutoCloseable reserve(long bytes){ return reserve("auto_redpacket", bytes); }
    public static AutoCloseable reserve(String feature, long bytes){
        if (!feature.equals("auto_redpacket") && !feature.equals("auto_transfer")) throw new IllegalArgumentException("Reply owner");
        AutoCloseable count=CHAINS.reserve(feature,1);
        try {
            AutoCloseable text=BYTES.reserve(feature,bytes);
            return ()->{try{text.close();}finally{count.close();}};
        } catch(RuntimeException failure){try{count.close();}catch(Exception ignored){}throw failure;}
    }
}