#version 150

// Poción de ciego al color: cómo ve alguien con deuteranopía (no distingue el rojo del verde), con la matriz de
// Machado, Oliveira y Fernandes (2009), gravedad 1. Intensidad va de 0 a 1.
uniform sampler2D DiffuseSampler;
uniform float Intensidad;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    vec3 d = vec3(dot(c, vec3(0.367322, 0.860646, -0.227968)),
                  dot(c, vec3(0.280085, 0.672501, 0.047413)),
                  dot(c, vec3(-0.011820, 0.042940, 0.968881)));
    fragColor = vec4(mix(c, clamp(d, 0.0, 1.0), Intensidad), 1.0);
}
