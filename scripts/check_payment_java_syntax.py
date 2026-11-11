"""Parse all payment Java sources using javac, without claiming dependency/type resolution."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
program = r'''import javax.tools.*;
import com.sun.source.util.JavacTask;
import java.util.*;
public class PaymentSyntax {
 public static void main(String[] paths) throws Exception {
  JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
  DiagnosticCollector<JavaFileObject> diagnostics=new DiagnosticCollector<>();
  try(StandardJavaFileManager files=compiler.getStandardFileManager(diagnostics,null,null)) {
   JavacTask task=(JavacTask)compiler.getTask(null,files,diagnostics,List.of("-proc:none","--release","17"),null,files.getJavaFileObjects(paths));
   for(var unit:task.parse()) { }
   boolean failed=false;
   for(var diagnostic:diagnostics.getDiagnostics()) if(diagnostic.getKind()==Diagnostic.Kind.ERROR) {
    System.err.println(diagnostic); failed=true;
   }
   if(failed) throw new AssertionError("Payment Java syntax invalid");
   System.out.println("PASS: javac parsed "+paths.length+" actual payment Java sources; no type or host integration verification");
  }
 }
}'''
sources = list((root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket').rglob('*.java'))
sources += list((root/'runtime/src/main/java/com/nice/mm/runtime/host/payment').glob('*.java'))
with tempfile.TemporaryDirectory(prefix='nice-payment-syntax-') as temporary:
    path=Path(temporary);(path/'PaymentSyntax.java').write_text(program)
    subprocess.run(['javac','-d',str(path),str(path/'PaymentSyntax.java')],check=True)
    subprocess.run(['java','-cp',str(path),'PaymentSyntax',*[str(source) for source in sources]],check=True)