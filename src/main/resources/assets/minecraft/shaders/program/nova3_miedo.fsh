#version 150

// Poción de miedo: todo en un verde enfermizo, la imagen que ondula despacio, la viñeta oscura que late con el corazón
// (Latido, de 0 a 1) y, a veces, una sombra que cruza por el borde (Sombra de 0 a 1 mientras cruza, negativa si no hay;
// LadoSombra 0 izquierda, 1 derecha). Nada parpadea deprisa: todo son fundidos lentos. Distorsion es el ajuste de
// accesibilidad «Efectos de distorsión».
uniform sampler2D DiffuseSampler;
uniform float Intensidad;
uniform float Distorsion;
uniform float Reloj;
uniform float Latido;
uniform float Sombra;
uniform float LadoSombra;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

void main() {
    float k = clamp(Intensidad, 0.0, 1.0);
    vec2 uv = texCoord;
    float onda = 0.004 * k * Distorsion;
    uv.x += sin(uv.y * 9.0 + Reloj * 1.3) * onda;
    uv.y += sin(uv.x * 7.0 + Reloj * 0.9) * onda * 0.6;
    vec3 c = texture(DiffuseSampler, clamp(uv, 0.0, 1.0)).rgb;
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    c = mix(c, vec3(l * 0.55, l * 0.85, l * 0.45), 0.5 * k);
    // viñeta que late
    vec2 d = texCoord - 0.5;
    float v = smoothstep(0.30, 0.80, length(d * vec2(1.3, 1.0)));
    c *= 1.0 - v * (0.45 + 0.35 * Latido) * k;
    // la sombra que cruza: una figura alargada y borrosa en el borde
    if (Sombra >= 0.0) {
        float x = mix(-0.15, 0.22, Sombra);
        if (LadoSombra > 0.5) x = 1.0 - x;
        float y = 0.45 + 0.08 * sin(Sombra * 3.1416);
        vec2 p = (texCoord - vec2(x, y)) * vec2(7.0, 2.2);
        float s = exp(-dot(p, p));
        float a = sin(Sombra * 3.1416);
        c *= 1.0 - s * 0.85 * a * k;
    }
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
