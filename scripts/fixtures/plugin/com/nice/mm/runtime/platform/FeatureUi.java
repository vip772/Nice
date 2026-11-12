package com.nice.mm.runtime.platform;
import com.nice.mm.core.feature.FeatureContext;
/** Only the notice transport is replaced in the host lifecycle test. */
public final class FeatureUi implements AutoCloseable {
 public static FeatureUi open(FeatureContext feature,android.app.Application application)throws Exception {
  FeatureUi ui=new FeatureUi();feature.own(ui);return ui;
 }
 public void notice(String text){} public void close(){}
}