"""3180 half-screen signatures and Android value containers, not ART/UI/result-delivery emulation."""
from pathlib import Path


def extend(fixtures):
    result = dict(fixtures)
    result['android/os/Bundle.java'] = result['android/os/Bundle.java'].replace(
        'public class Bundle extends BaseBundle implements Parcelable {',
        '''public class Bundle extends BaseBundle implements Parcelable {
 public Bundle(){} public Bundle(Bundle other){values.putAll(other.values);extra.putAll(other.extra);}
 public void putAll(Bundle other){values.putAll(other.values);extra.putAll(other.extra);}
 public void putBundle(String key,Bundle value){extra.put(key,value);}
 public Bundle getBundle(String key){return (Bundle)extra.get(key);}
''')
    result['android/content/Intent.java'] = result['android/content/Intent.java'].replace(
        'private android.os.Bundle extras=new android.os.Bundle();',
        '''private android.os.Bundle extras=new android.os.Bundle();
 public Intent(){} public Intent(Intent other){extras=new android.os.Bundle(other.extras);}
 public Intent putExtra(String key,android.os.Bundle value){extras.putBundle(key,value);return this;}
 public android.os.Bundle getBundleExtra(String key){return extras.getBundle(key);}
''').replace('extras=value;return this;', 'extras.putAll(value);return this;')
    base = Path(__file__).parent / 'fixtures/half-album-platform'
    for path in base.rglob('*.java'):
        result[path.relative_to(base).as_posix()] = path.read_text()
    return result
