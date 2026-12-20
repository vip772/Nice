"""Isolated layout bodies for the immersive installer's chat callbacks."""


def footer_fixtures(sources):
    # Keep the shared payment and swipe doubles untouched. The real
    # layouts inherit two different onLayout methods on both verified builds.
    result = {}
    for widget in ('FrameLayout', 'LinearLayout'):
        key = 'android/widget/' + widget + '.java'
        body = sources[key]
        start = body.index('{', body.index('class ' + widget)) + 1
        result[key] = (body[:start] +
                       'protected void onLayout(boolean c, int l, int t, int r, int b) {}' + body[start:])

    def widget_type(name, parent, members=''):
        package, simple = name.rsplit('.', 1)
        result[name.replace('.', '/') + '.java'] = f'''package {package};
public class {simple} extends {parent} {{
    public {simple}(android.content.Context context) {{ super(context); }}
    {members}
}}
'''

    chat = 'com.tencent.mm.pluginsdk.ui.chat.'
    keyboard = 'com.tencent.mm.ui.KeyboardLinearLayout'
    widget_type('android.widget.EditText', 'android.widget.TextView')
    widget_type('android.widget.Button', 'android.widget.TextView')
    widget_type(keyboard, 'android.widget.LinearLayout',
                'public void onLayout(boolean c, int l, int t, int r, int b) {}')
    widget_type(chat + 'ChattingUILayout', keyboard,
                'public boolean fitSystemWindows(android.graphics.Rect r) { return true; }')
    widget_type(chat + 'ChatFooter', 'android.widget.FrameLayout',
                'public void onAttachedToWindow() {} public void onDetachedFromWindow() {}')
    for name in ('ChatFooterBottom', 'AppPanel', 'AppGrid'):
        widget_type(chat + name, 'android.widget.LinearLayout')
    widget_type('com.tencent.mm.pluginsdk.ui.SpeechInputLayout', 'android.widget.FrameLayout')
    widget_type('com.tencent.mm.emoji.panel.EmojiPanelGroupView', 'androidx.recyclerview.widget.RecyclerView')
    widget_type('com.tencent.mm.emoji.panel.EmojiPanelRecyclerView', 'androidx.recyclerview.widget.RecyclerView')
    widget_type('com.tencent.mm.view.SmileyPanelImpl', 'android.widget.LinearLayout', '''
    public Object f;
    public void setPanelBackgroundColor(int color) {}''')
    result['com/tencent/mm/pluginsdk/ui/chat/c.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;
public class c {
    public android.view.View getView(int i, android.view.View v, android.view.ViewGroup grid) { return v; }
}'''
    return result
