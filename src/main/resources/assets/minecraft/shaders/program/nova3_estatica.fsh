#version 150

// Poción de estática: interferencia como la de una tele mal sintonizada. Grano que cambia, filas que saltan de lado,
// los colores separados y una franja que baja despacio. Intensidad sube a ráfagas; Distorsion es el ajuste de
// accesibilidad «Efectos de distorsión» (mueve la imagen y, con menos peso, el grano y la franja; las ráfagas ya llegan
// escaladas en Intensidad); Reloj va en segundos.
uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Intensidad;
uniform float Distorsion;
uniform float Reloj;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

float azar(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    float k = clamp(Intensidad, 0.0, 1.5);
    float mueve = k * Distorsion;
    vec2 uv = texCoord;
    // filas que saltan (cambian unas veinte veces por segundo)
    float fila = floor(uv.y * InSize.y / 4.0);
    float paso = floor(Reloj * 20.0);
    float salta = step(1.0 - 0.10 * k, azar(vec2(fila, paso)));
    uv.x += salta * (azar(vec2(fila + 3.0, paso)) - 0.5) * 0.06 * mueve;
    // colores separados
    float sep = 0.003 * mueve + oneTexel.x;
    vec3 c;
    c.r = texture(DiffuseSampler, clamp(uv + vec2(sep, 0.0), 0.0, 1.0)).r;
    c.g = texture(DiffuseSampler, clamp(uv, 0.0, 1.0)).g;
    c.b = texture(DiffuseSampler, clamp(uv - vec2(sep, 0.0), 0.0, 1.0)).b;
    // grano
    float ruido = azar(floor(texCoord * InSize / 2.0) + vec2(paso * 7.0, paso * 3.0));
    float suave = mix(0.35, 1.0, clamp(Distorsion, 0.0, 1.0));
    c = mix(c, vec3(ruido), clamp(0.12 + 0.35 * k, 0.0, 0.7) * suave);
    // la franja que baja
    float franja = fract(texCoord.y * 0.8 + Reloj * 0.25);
    c *= 1.0 - 0.18 * k * suave * smoothstep(0.0, 0.05, franja) * smoothstep(0.12, 0.05, franja);
    // líneas de barrido
    c *= 0.92 + 0.08 * sin(texCoord.y * InSize.y * 1.5);
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
