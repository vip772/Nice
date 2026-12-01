from pathlib import Path
import ast
import json
import sys

source = Path('/root/Nice/scripts/check_floating_header.py')
sys.path.insert(0, str(source.parent))
compiler = json.loads(Path('/root/Nice/docs/evidence/notice-friend-style-20261201/validation/sdk-final-20261201a/command.json').read_text())[3].split(':')
assert len(compiler) == 8 and all(Path(path).is_file() for path in compiler)
stdlib = next(Path(path) for path in compiler if path.endswith('/kotlin-stdlib-2.4.20.jar'))
class CompilerLibraries:
    def glob(self, pattern):
        assert pattern == '*.jar'
        return [Path(path) for path in compiler]

tree = ast.parse(source.read_text())
boundary = next(i for i, node in enumerate(tree.body) if isinstance(node, ast.FunctionDef) and node.name == 'run')
namespace = {'__file__': str(source), '__name__': '__main__'}
sys.argv[0] = str(source)
exec(compile(ast.Module(tree.body[:boundary], []), str(source), 'exec'), namespace)
namespace['libs'] = CompilerLibraries()
namespace['deps'] = [stdlib if path.name == 'kotlin-stdlib-2.4.0.jar' else path for path in namespace['deps']]
exec(compile(ast.Module(tree.body[boundary:], []), str(source), 'exec'), namespace)
