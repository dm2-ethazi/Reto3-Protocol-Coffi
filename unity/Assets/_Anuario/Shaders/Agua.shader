// Agua de cripta (estanque y charcos), con las ideas del agua de los juegos actuales:
//  - se ve el fondo a través del agua (textura opaca de URP) con refracción por las ondas;
//  - cuanta más agua hay entre la superficie y el fondo, más se oscurece y toma su color (absorción por profundidad);
//  - reflejo de Fresnel: casi transparente mirando hacia abajo y casi espejo mirando de lado;
//  - destellos de las antorchas y velas (todas las luces de punto, también en Forward+) en las ondas;
//  - dos capas de ondas que se mueven en direcciones distintas y un borde húmedo y oscuro donde toca la piedra.
// Necesita Depth Texture y Opaque Texture activadas en el URP Asset (lo están en PC y Clase).
Shader "Anuario/Agua"
{
    Properties
    {
        _ColorSomero ("Tinte del agua poco profunda", Color) = (0.55, 0.62, 0.58, 1)
        _ColorProfundo ("Color del agua profunda", Color) = (0.008, 0.016, 0.014, 1)
        _Absorcion ("Absorción por metro", Float) = 5
        _Olas ("Normal de las ondas", 2D) = "bump" {}
        _TamOlas ("Tamaño de las ondas (m)", Float) = 1.6
        _FuerzaOlas ("Fuerza de las ondas", Range(0, 2)) = 0.6
        _VelocidadA ("Velocidad capa A (m/s)", Vector) = (0.03, 0.018, 0, 0)
        _VelocidadB ("Velocidad capa B (m/s)", Vector) = (-0.021, 0.027, 0, 0)
        _Refraccion ("Refracción", Range(0, 0.2)) = 0.05
        _ColorReflejo ("Reflejo (cuando no hay sonda)", Color) = (0.035, 0.04, 0.045, 1)
        _FuerzaReflejo ("Fuerza del reflejo de la sonda", Range(0, 1)) = 0.35
        _Brillo ("Brillo de los destellos", Range(0, 20)) = 6
        _Dureza ("Dureza de los destellos", Range(16, 2048)) = 600
        _BordeHumedo ("Ancho del borde húmedo (m)", Float) = 0.06
        [Toggle] _Depurar ("Depurar: 1 fondo, 2 espesor", Float) = 0
    }

    SubShader
    {
        Tags { "RenderPipeline" = "UniversalPipeline" "Queue" = "Transparent-10" "RenderType" = "Transparent" "IgnoreProjector" = "True" }

        Pass
        {
            Name "Agua"
            Tags { "LightMode" = "UniversalForward" }
            ZWrite On
            Cull Back
            Blend Off

            HLSLPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #pragma multi_compile_fog
            #pragma multi_compile _ _ADDITIONAL_LIGHTS
            #pragma multi_compile _ _CLUSTER_LIGHT_LOOP
            #pragma multi_compile _ _MAIN_LIGHT_SHADOWS _MAIN_LIGHT_SHADOWS_CASCADE

            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Core.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Lighting.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/DeclareDepthTexture.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/DeclareOpaqueTexture.hlsl"

            TEXTURE2D(_Olas); SAMPLER(sampler_Olas);
            CBUFFER_START(UnityPerMaterial)
                half4 _ColorSomero, _ColorProfundo, _ColorReflejo;
                float4 _Olas_ST, _VelocidadA, _VelocidadB;
                float _Depurar, _Absorcion, _TamOlas, _FuerzaOlas, _Refraccion, _FuerzaReflejo, _Brillo, _Dureza, _BordeHumedo;
            CBUFFER_END

            struct Entrada { float4 positionOS : POSITION; float3 normalOS : NORMAL; };
            struct Salida
            {
                float4 positionCS : SV_POSITION;
                float3 positionWS : TEXCOORD0;
                float4 screenPos : TEXCOORD1;
                float fog : TEXCOORD2;
            };

            Salida vert(Entrada i)
            {
                Salida o;
                VertexPositionInputs p = GetVertexPositionInputs(i.positionOS.xyz);
                o.positionCS = p.positionCS; o.positionWS = p.positionWS;
                o.screenPos = ComputeScreenPos(p.positionCS);
                o.fog = ComputeFogFactor(p.positionCS.z);
                return o;
            }

            half3 Ondas(float2 xz)
            {
                float t = _Time.y;
                half3 a = UnpackNormal(SAMPLE_TEXTURE2D(_Olas, sampler_Olas, xz / _TamOlas + _VelocidadA.xy * t / _TamOlas));
                half3 b = UnpackNormal(SAMPLE_TEXTURE2D(_Olas, sampler_Olas, xz / (_TamOlas * 0.43) + _VelocidadB.xy * t / (_TamOlas * 0.43)));
                half2 d = (a.xy + b.xy * 0.7) * _FuerzaOlas;
                return normalize(half3(d.x, 1, d.y));     // la superficie es horizontal: tangente X, normal Y, bitangente Z
            }

            half4 frag(Salida i) : SV_Target
            {
                float3 pos = i.positionWS;
                half3 n = Ondas(pos.xz);
                float3 v = normalize(GetWorldSpaceViewDir(pos));
                float2 uv = i.screenPos.xy / i.screenPos.w;

                // espesor de agua hasta el fondo, en la línea de vista
                float superficie = i.screenPos.w;
                float fondo = LinearEyeDepth(SampleSceneDepth(uv), _ZBufferParams);
                float espesor = max(0, fondo - superficie);

                // refracción: se desplaza el fondo con las ondas, pero sin coger lo que hay delante del agua
                float2 uvR = uv + n.xz * _Refraccion * saturate(espesor * 2);
                float fondoR = LinearEyeDepth(SampleSceneDepth(uvR), _ZBufferParams);
                if (fondoR < superficie) uvR = uv; else espesor = max(0, fondoR - superficie);
                half3 fondoColor = SampleSceneColor(uvR);
                if (_Depurar > 1.5) return half4(saturate(espesor).xxx, 1);
                if (_Depurar > 0.5) return half4(fondoColor, 1);

                // absorción: el fondo se apaga y el agua toma su color con la profundidad (en vertical, no en la línea de vista)
                float prof = espesor * saturate(dot(v, float3(0, 1, 0)) + 0.15);
                half absorbe = 1 - exp(-prof * _Absorcion);
                half3 cuerpo = lerp(fondoColor * _ColorSomero.rgb, _ColorProfundo.rgb, absorbe);

                // reflejo de Fresnel (Schlick, agua: F0 = 0,02)
                half fres = 0.02 + 0.98 * pow(1 - saturate(dot(n, v)), 5);
                half3 r = reflect(-v, n);
                half3 sonda = GlossyEnvironmentReflection(r, pos, 0.05h, 1.0h, uv);
                half3 reflejo = _ColorReflejo.rgb + sonda * _FuerzaReflejo;
                half3 col = lerp(cuerpo, reflejo, fres);

                // destellos de todas las luces (antorchas, velas, Lumos)
                InputData inputData = (InputData)0;   // con este nombre: lo usan las macros LIGHT_LOOP de Forward+
                inputData.positionWS = pos; inputData.normalizedScreenSpaceUV = uv; inputData.normalWS = n; inputData.viewDirectionWS = v;
                half3 brillos = 0, tinte = 0;
                Light principal = GetMainLight();
                brillos += principal.color * principal.distanceAttenuation * pow(saturate(dot(n, normalize(principal.direction + v))), _Dureza);
                #if defined(_ADDITIONAL_LIGHTS)
                uint numLuces = GetAdditionalLightsCount();
                #if USE_CLUSTER_LIGHT_LOOP
                UNITY_LOOP for (uint li = 0; li < min(URP_FP_DIRECTIONAL_LIGHTS_COUNT, MAX_VISIBLE_LIGHTS); li++)
                {
                    Light l = GetAdditionalLight(li, pos, half4(1, 1, 1, 1));
                    brillos += l.color * l.distanceAttenuation * pow(saturate(dot(n, normalize(l.direction + v))), _Dureza);
                }
                #endif
                LIGHT_LOOP_BEGIN(numLuces)
                    Light l = GetAdditionalLight(lightIndex, pos, half4(1, 1, 1, 1));
                    half3 h = normalize(l.direction + v);
                    brillos += l.color * l.distanceAttenuation * pow(saturate(dot(n, h)), _Dureza);
                    tinte += l.color * l.distanceAttenuation * 0.012 * saturate(dot(n, l.direction));   // la luz tiñe un poco la superficie
                LIGHT_LOOP_END
                #endif
                col += brillos * _Brillo * (0.35 + fres) + tinte;

                // borde húmedo: donde el agua apenas cubre la piedra se oscurece (la piedra mojada)
                half borde = 1 - saturate(espesor / max(_BordeHumedo, 1e-4));
                col *= lerp(1, 0.55, borde * 0.6);

                col = MixFog(col, i.fog);
                return half4(col, 1);
            }
            ENDHLSL
        }
    }
    FallBack Off
}
