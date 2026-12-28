#version 300 es
precision highp float;
in vec2 vUv;
out vec4 outPressure;
uniform sampler2D uField, uPressure;
uniform float uCell;
void main(){
    vec2 x=vec2(uCell,0.), y=vec2(0.,uCell);
    float l=texture(uPressure,vUv-x).r, r=texture(uPressure,vUv+x).r;
    float b=texture(uPressure,vUv-y).r, t=texture(uPressure,vUv+y).r;
    float div=.5*(texture(uField,vUv+x).x-texture(uField,vUv-x).x
        +texture(uField,vUv+y).y-texture(uField,vUv-y).y);
    outPressure=vec4((l+r+b+t-div)*.25,0.,0.,1.);
}
