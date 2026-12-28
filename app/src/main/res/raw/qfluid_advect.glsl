#version 300 es
precision highp float;
in vec2 vUv;
out vec4 outField;
uniform sampler2D uField;
uniform float uDt, uTime, uEnergy, uPulse, uCell;
uniform vec4 uTouch; // x, y, pressed, turbulence
uniform vec2 uDrag;
void main() {
    vec2 uv = vUv;
    vec2 vel = texture(uField, uv).xy;
    vec2 back = clamp(uv - vel * uDt, vec2(uCell * .5), vec2(1.0 - uCell * .5));
    vec4 field = texture(uField, back);
    vec2 a = uv - vec2(.34 + .13*cos(uTime*.38), .5+.14*sin(uTime*.43));
    vec2 b = uv - vec2(.67+.09*sin(uTime*.29), .42+.12*cos(uTime*.36));
    float g1 = exp(-dot(a,a)*12.0);
    float g2 = exp(-dot(b,b)*18.0);
    vec2 force = (vec2(-a.y, a.x)*g1 - vec2(-b.y,b.x)*g2)*.72*uEnergy;
    vec2 touchDelta = uv-uTouch.xy;
    float touchG = exp(-dot(touchDelta,touchDelta)*60.);
    force += (uDrag*4.5 + vec2(-touchDelta.y,touchDelta.x)*2.2) * touchG * uTouch.z;
    float dist = length(uv-.5);
    float waveOffset = (dist-uPulse*.68)*18.;
    float wave = exp(-waveOffset*waveOffset)*max(0., 1.-uPulse);
    force += (uv-.5) * wave * 2.7;
    vel = field.xy * exp(-uDt*1.35) + force*uDt;
    vel = clamp(vel, vec2(-.65),vec2(.65));
    if (uv.x < uCell || uv.x > 1.-uCell) vel.x=0.;
    if (uv.y < uCell || uv.y > 1.-uCell) vel.y=0.;
    float source = .24+.49*g1+.16*g2+.11*sin(18.*a.x+uTime*.9)*g1;
    float dye = mix(field.z, source, min(1.,uDt*.43));
    dye = clamp(dye+uDt*(touchG*uTouch.z*.7+wave*.5),0.,1.);
    outField=vec4(vel,dye,1.);
}
