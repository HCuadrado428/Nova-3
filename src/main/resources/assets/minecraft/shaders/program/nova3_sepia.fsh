#version 150

// Poción de sepia: la imagen en tonos de foto antigua, con una viñeta suave. Con Gris = 1 (la fuerte), en blanco y
// negro. Intensidad va de 0 a 1 (entra y sale poco a poco).
uniform sampler2D DiffuseSampler;
uniform float Gris;
uniform float Intensidad;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 sepia = vec3(dot(c, vec3(0.393, 0.769, 0.189)), dot(c, vec3(0.349, 0.686, 0.168)), dot(c, vec3(0.272, 0.534, 0.131)));
    vec3 r = mix(sepia, vec3(l), Gris);
    vec2 d = texCoord - 0.5;
    r *= 1.0 - dot(d, d) * 0.7;
    fragColor = vec4(mix(c, clamp(r, 0.0, 1.0), Intensidad), 1.0);
}
