import com.nice.mm.core.feature.*;
import java.util.*;
public final class BudgetSnapshot {
 public static void main(String[] args) throws Exception {
  var definitions = FeatureDefinitions.all();
  var plan = new FeatureResourcePlan(definitions);
  System.out.println("count	" + plan.features());
  for (var component : FeatureBudget.class.getRecordComponents()) {
   long total = 0;
   for (var definition : definitions) total += ((Number)component.getAccessor().invoke(definition.budget())).longValue();
   System.out.println("total	" + component.getName() + "	" + total);
  }
  System.out.println("limit	cacheBytes	" + FeatureResourcePlan.MAX_CACHE_BYTES);
  for (var entry : new TreeMap<>(plan.modifyingPartitions()).entrySet())
   System.out.println("modifyingPartition	"+entry.getKey()+"	"+entry.getValue());
  for (var entry : new TreeMap<>(plan.handlePartitions()).entrySet())
   System.out.println("handlePartition	"+entry.getKey()+"	"+entry.getValue());
  for (var definition : definitions)
   if (Set.of("script_plugins","message_details","chat_time_style","auto_redpacket","auto_transfer","remove_restrictions","group_rename_monitor","group_leave_monitor").contains(definition.id()))
    for (var component : FeatureBudget.class.getRecordComponents())
     System.out.println("feature	"+definition.id()+"	"+component.getName()+"	"+component.getAccessor().invoke(definition.budget()));
 }
}
