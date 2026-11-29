package dx0;
public final class r {
    public final String xml;
    private r(String xml){this.xml=xml;}
    public static r v(String xml){com.nice.mm.runtime.NotificationActionFixture.boundary("xml-parse");if(!xml.contains("<appmsg")||!xml.contains("</appmsg>"))return null;return new r(xml);}
}
