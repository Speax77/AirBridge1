#version 300 es
precision highp float;
in vec2 vUv;
out vec4 outField;
uniform sampler2D uField,uPressure;
uniform float uCell;
void main(){
    vec2 x=vec2(uCell,0.), y=vec2(0.,uCell);
    vec4 state=texture(uField,vUv);
    vec2 grad=.5*vec2(texture(uPressure,vUv+x).r-texture(uPressure,vUv-x).r,
        texture(uPressure,vUv+y).r-texture(uPressure,vUv-y).r);
    vec2 v=clamp(state.xy-grad,vec2(-.65),vec2(.65));
    if(vUv.x<uCell||vUv.x>1.-uCell)v.x=0.;
    if(vUv.y<uCell||vUv.y>1.-uCell)v.y=0.;
    outField=vec4(v,state.z,1.);
}
