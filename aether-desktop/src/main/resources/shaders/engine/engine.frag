#version 410 core

in vec2 vUv;
in vec3 w;
in vec3 n;

out vec4 c;

uniform sampler2D tex;
uniform vec3 tint;
uniform float emissive;
uniform float opacity;
uniform int ssao;
uniform int shadows;
uniform int ibl;
uniform int importedModel;
uniform int modelTextured;
uniform int hasBaseColorTexture;
uniform int hasNormalTexture;
uniform int hasMetallicRoughnessTexture;
uniform sampler2D normalTex;
uniform sampler2D metallicRoughnessTex;
uniform float metallicFactor;
uniform float roughnessFactor;
uniform float normalScale;
uniform vec3 cameraPosition;

vec3 safeNormalize(vec3 value, vec3 fallback) {
    return dot(value,value) > 1e-12 ? normalize(value) : fallback;
}

// Derive the tangent frame from animated world positions and UVs, including mirrored UV islands.
vec3 surfaceNormal(vec3 N) {
    if (hasNormalTexture == 0) return N;
    vec3 dx = dFdx(w), dy = dFdy(w);
    vec2 ux = dFdx(vUv), uy = dFdy(vUv);
    float determinant = ux.x * uy.y - ux.y * uy.x;
    if (abs(determinant) < 1e-10) return N;
    vec3 T = (dx * uy.y - dy * ux.y) / determinant;
    vec3 B = (dy * ux.x - dx * uy.x) / determinant;
    T -= N * dot(N,T);
    if (dot(T,T) < 1e-12) return N;
    T = normalize(T);
    B = normalize(cross(N,T)) * (dot(cross(N,T),B) < 0.0 ? -1.0 : 1.0);
    vec3 mapped = texture(normalTex,vUv).xyz * 2.0 - 1.0;
    mapped.xy *= normalScale;
    return safeNormalize(mat3(T,B,N) * mapped,N);
}

vec3 metallicRoughnessLighting(vec3 albedo, vec3 N, vec3 L, vec3 env, float shadow, float ao) {
    vec4 channels = hasMetallicRoughnessTexture == 1 ? texture(metallicRoughnessTex,vUv) : vec4(1.0);
    float metallic = clamp(metallicFactor * channels.b,0.0,1.0);
    float roughness = clamp(roughnessFactor * channels.g,0.045,1.0);
    vec3 V = safeNormalize(cameraPosition-w,N);
    vec3 H = safeNormalize(L+V,N);
    float nl = max(dot(N,L),0.0), nv = max(dot(N,V),0.0001), nh = max(dot(N,H),0.0);
    float alpha = roughness * roughness, a2 = alpha * alpha;
    float denominator = nh * nh * (a2-1.0) + 1.0;
    float D = a2 / max(3.14159265 * denominator * denominator,1e-7);
    float k = (roughness+1.0) * (roughness+1.0) / 8.0;
    float G = nv / (nv*(1.0-k)+k) * nl / (nl*(1.0-k)+k);
    vec3 F0 = mix(vec3(0.04),albedo,metallic);
    vec3 F = F0 + (1.0-F0) * pow(1.0-max(dot(H,V),0.0),5.0);
    vec3 specular = D * G * F / max(4.0*nv*nl,0.0001);
    vec3 diffuse = (1.0-F) * (1.0-metallic) * albedo / 3.14159265;
    vec3 ambient = albedo * env * (1.0-metallic) + F0 * env * (1.0-0.5*roughness);
    return ((diffuse+specular) * nl * 2.7 * shadow + ambient) * ao;
}

void main() {
    vec3 N = normalize(n);
    if (modelTextured == 1 && !gl_FrontFacing) N = -N;
    N = surfaceNormal(N);
    vec3 L = normalize(vec3(-0.45, 0.8, 0.3));
    float light = max(dot(N, L), 0.0) * 0.72 + 0.28;
    vec3 sky = mix(vec3(0.025, 0.06, 0.14), vec3(0.32, 0.58, 0.95), N.y * 0.5 + 0.5);
    vec3 env = ibl == 1 ? sky * (0.22 + 0.35 * max(N.y, 0.0)) : vec3(0.035);
    float shadow = 1.0;
    if (shadows == 1)
        shadow = 1.0 - 0.52 * exp(-dot(w.xz - vec2(0.1, 0.35), w.xz - vec2(0.1, 0.35)) * 0.32)
                * smoothstep(-1.3, -0.8, w.y);
    float ao = 1.0;
    if (ssao == 1)
        ao = 1.0 - 0.38 * exp(-dot(w.xz - vec2(0.05, 1.2), w.xz - vec2(0.05, 1.2)) * 2.8)
                * smoothstep(-1.3, -0.8, w.y);
    vec3 albedo = hasBaseColorTexture == 1 ? texture(tex,vUv).rgb * tint
                : importedModel == 1 ? tint : texture(tex, vUv).rgb * tint;
    if (modelTextured == 1) {
        c = vec4(metallicRoughnessLighting(albedo,N,L,env,shadow,ao) + albedo*emissive,opacity);
        return;
    }
    c = vec4(albedo * (light * shadow * ao + env) + albedo * emissive, opacity);
}
