#version 300 es
precision highp float;
in vec2 vUv;
out vec4 outColor;
uniform sampler2D uField,uBackground;
uniform vec3 uColor;
uniform float uTime,uEnergy,uPulse,uBackgroundOn,uShape,uLight,uLevel;
uniform vec4 uTouch,uWallpaperMap;
uniform vec2 uStretch;
uniform float uSurface[48];

float square(float x) { return x*x; }

float surfaceHeight(float x) {
    float sampleAt = clamp(x, 0., 1.) * 47.;
    int a = int(floor(sampleAt));
    int b = min(a + 1, 47);
    return mix(uSurface[a], uSurface[b], fract(sampleAt));
}

vec3 backdrop(vec2 uv) {
    return texture(uBackground, clamp(uWallpaperMap.xy + vec2(uv.x, 1.-uv.y)*uWallpaperMap.zw, 0., 1.)).rgb;
}

void main() {
    // An irregular, flattened drop rather than a circular convex magnifier.
    vec2 p=(vUv-.5)*2.;
    p -= uStretch*.06;
    p.x /= 1.+abs(uStretch.x)*.11;
    p.y /= .94+abs(uStretch.y)*.09;
    vec2 touchPoint=(uTouch.xy-.5)*2.;
    float angle=atan(p.y,p.x+1e-5);
    float press=exp(-dot(p-touchPoint,p-touchPoint)*14.)*uShape*.055;
    float t=uTime*uEnergy;
    float radius=.835 + .027*cos(angle*3.+.65+t*.28)
        + .021*sin(angle*2.-.55+t*.17) + .018*sin(angle*5.+1.6+t*.24)-press;
    float d=length(p)/radius;
    float aa=max(fwidth(d),.003);
    float mask=1.-smoothstep(1.-aa,1.+aa,d);
    if(mask<.001){outColor=vec4(0.);return;}

    vec2 point=p/radius;
    vec2 uv=clamp(.5+point*.46,.003,.997);
    vec4 fluid=texture(uField,uv);

    // The independent free surface rises at the wall and sloshes with the height field.
    float meniscus=.025*smoothstep(.69,.98,abs(point.x));
    float level=uLevel+surfaceHeight(point.x*.5+.5)+meniscus;
    float delta=point.y-level;
    float width=max(fwidth(delta)*1.15,.006);
    float liquid=1.-smoothstep(-width,width,delta);
    float depth=clamp((level-point.y)*.93,0.,1.);

    // Soft, advected tint. Keep both phases translucent so the real wallpaper
    // behind this TextureView remains visible at its original scale.
    float density=smoothstep(.10,.82,fluid.z);
    vec3 bodyTint=mix(uColor*.86, mix(uColor,vec3(.90,.96,1.),.55), density);
    vec3 clearTint=mix(vec3(.72,.81,.96), uColor, .18);
    vec3 liquidTint=mix(bodyTint*.86, bodyTint, .25+.55*(1.-depth));
    vec3 color=mix(clearTint, liquidTint, liquid);
    color=mix(color,vec3(.92,.96,1.), .16*liquid*(1.-depth));
    if(uLight<.5) color=mix(color,vec3(.11,.15,.23),.18*(1.-liquid));

    // Only a local optical displacement near the skin and moving liquid:
    // use a difference of two aligned backdrop samples, not the image itself.
    float nearEdge=smoothstep(.83,1.,d);
    if(uBackgroundOn>.5) {
        vec2 offset=(point*nearEdge*.027 + fluid.xy*.025*liquid);
        vec3 change=clamp(backdrop(vUv+offset)-backdrop(vUv),vec3(-.25),vec3(.25));
        color+=change*.78;
    }
    float surfaceLine=exp(-square(delta/max(width*1.35,.011)));
    float surfaceGlow=exp(-square((delta+.036)/.055)) * liquid;
    float lowerShade=exp(-square((delta+.022)/.027))*liquid;
    // Thin, asymmetric edge highlights. No full white spherical ring.
    float lit=.16+.84*smoothstep(-.25,.9,dot(normalize(point+vec2(1e-5,0.)),normalize(vec2(-.65,.80))));
    float skin=exp(-square((d-.976)/max(aa*1.1,.010)));
    float shoulder=exp(-square((d-.92)/.035))*smoothstep(.45,.96,lit);
    float subtleRipple=exp(-square((length(point)-uPulse*.95)*23.))*(1.-uPulse)*liquid;
    color-=vec3(.05,.06,.08)*lowerShade;
    color+=vec3(.16,.19,.23)*surfaceGlow+vec3(.20,.23,.26)*surfaceLine
        +vec3(.18,.19,.21)*skin*lit+shoulder*.075+subtleRipple*.055;
    color=clamp(color,0.,1.);

    float opacity=mix(.115,.57+.085*depth,liquid);
    opacity+=surfaceLine*.17+skin*(.11+.20*lit)+shoulder*.07;
    opacity=clamp(opacity,0.,.84)*mask;
    outColor=vec4(color*opacity,opacity);
}
