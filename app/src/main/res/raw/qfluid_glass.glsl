#version 300 es
precision highp float;
in vec2 vUv;
out vec4 outColor;
uniform sampler2D uField,uBackground;
uniform vec3 uColor;
uniform float uTime,uEnergy,uPulse,uBackgroundOn,uShape,uLight;
uniform vec4 uTouch,uWallpaperMap; // xy: origin, zw: scale in source image
uniform vec2 uStretch;
vec3 backdrop(vec2 uv){
    vec3 base=mix(vec3(.079,.065,.17),vec3(.83,.85,.96),uLight);
    if(uBackgroundOn>.5) return texture(uBackground,clamp(uWallpaperMap.xy+vec2(uv.x,1.-uv.y)*uWallpaperMap.zw,0.,1.)).rgb;
    return base;
}
void main(){
    vec2 p=(vUv-.5)*2.;
    p -= uStretch*.12;
    p.x /= 1.+abs(uStretch.x)*.17;
    p.y /= 1.+abs(uStretch.y)*.17;
    float r0=length(p);
    vec2 tn=(uTouch.xy-.5)*2.;
    float press=exp(-dot(p-tn,p-tn)*13.)*uShape*.07;
    float angle=atan(p.y,p.x+1e-5);
    float radius=.81+.010*sin(uTime*1.6+angle*3.)*uEnergy-press;
    float d=r0/radius;
    float aa=max(fwidth(d),.003);
    float alpha=1.-smoothstep(.986,1.01+aa,d);
    if(alpha<.003){outColor=vec4(0.);return;}
    vec2 point=p/radius;
    vec2 uv=clamp(.5+point*.47, .003, .997);
    vec4 fluid=texture(uField,uv);
    float z=sqrt(max(.0001,1.-dot(point,point)));
    vec3 n=normalize(vec3(point, z));
    vec2 offset=point*(1.-z)*.24+fluid.xy*.13;
    vec2 refUV=vUv+offset;
    vec3 glass=backdrop(refUV);
    float dye=fluid.z;
    vec3 tint=mix(uColor,uColor.bgr,.29*clamp(dye*1.4,0.,1.));
    float cloud=smoothstep(.17,.76,dye+.06*sin(9.*uv.x+8.*uv.y));
    float innerRim=pow(max(0.,1.-z),2.2);
    vec3 c=mix(glass,tint,.22+.43*cloud+.15*innerRim);
    float ringDistance=(d-.956)*61.;
    float ring=exp(-ringDistance*ringDistance);
    float fresnel=pow(max(0.,1.-z),3.2);
    float top=max(0.,dot(n,normalize(vec3(-.58,.78,.39))));
    float spec=pow(max(0.,dot(n,normalize(vec3(-.44,.61,.72)))),28.);
    float longDistance=(d-.84)*23.;
    float longSpec=exp(-longDistance*longDistance)*smoothstep(.16,.95,top);
    float waveDistance=(length(uv-.5)-uPulse*.67)*45.;
    float wave=exp(-waveDistance*waveDistance)*max(0.,1.-uPulse);
    c+=vec3(.18,.19,.22)*fresnel+vec3(.34,.36,.42)*ring*(.12+.88*top)+spec*.4+longSpec*.15+wave*.16;
    c-=vec3(.10,.10,.13)*smoothstep(.1,.9,-point.y)*innerRim*(1.-.65*uLight);
    c=clamp(c,0.,1.);
    float opacity=(.83+.15*fresnel)*alpha;
    outColor=vec4(c*opacity,opacity);
}
