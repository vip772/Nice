package android.graphics;

public class Paint {
    private Shader shader;

    public Shader getShader() {
        return shader;
    }

    public Shader setShader(Shader value) {
        Shader old = shader;
        shader = value;
        return old;
    }
}
