#version 150

// Poción de visión térmica: el mundo, frío (azules y morados según lo claro que sea) y con un poco de grano de
// pantalla; los seres vivos se ven aparte, con el contorno de brillo del juego en colores de calor.
uniform sampler2D DiffuseSampler;
uniform vec2 InSize;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 frio = mix(vec3(0.02, 0.02, 0.10), vec3(0.16, 0.20, 0.52), smoothstep(0.0, 0.6, l));
    frio = mix(frio, vec3(0.42, 0.50, 0.78), smoothstep(0.6, 1.0, l));
    frio *= 0.94 + 0.06 * sin(texCoord.y * InSize.y * 1.2);
    fragColor = vec4(frio, 1.0);
}
