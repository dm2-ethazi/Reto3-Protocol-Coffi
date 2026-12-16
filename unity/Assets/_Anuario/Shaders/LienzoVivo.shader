// Lienzo de los retratos que se mueven (como los cuadros mágicos): la imagen respira (se estira un poco desde abajo),
// la parte de arriba (la cabeza) se balancea despacio y, mientras habla, la zona de la boca se abre y se cierra.
// Iluminado como URP Lit simple (luz principal y luces de punto, también en Forward+) para que lo alumbre el foco.
Shader "Anuario/LienzoVivo"
{
    Properties
    {
        _BaseMap ("Imagen", 2D) = "white" {}
        _BaseColor ("Tinte", Color) = (1, 1, 1, 1)
        _Vida ("Cuánto se mueve", Range(0, 2)) = 1
        _Habla ("Hablando (0-1)", Range(0, 1)) = 0
        _Fase ("Fase (cada retrato distinta)", Float) = 0
        _Boca ("Boca (x, y en UV)", Vector) = (0.5, 0.62, 0, 0)
    }
    SubShader
    {
        Tags { "RenderPipeline" = "UniversalPipeline" "RenderType" = "Opaque" "Queue" = "Geometry" }
        Pass
        {
            Name "ForwardLit"
            Tags { "LightMode" = "UniversalForward" }
            HLSLPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #pragma multi_compile_fog
            #pragma multi_compile _ _ADDITIONAL_LIGHTS
            #pragma multi_compile _ _CLUSTER_LIGHT_LOOP
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Core.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Lighting.hlsl"

            TEXTURE2D(_BaseMap); SAMPLER(sampler_BaseMap);
            CBUFFER_START(UnityPerMaterial)
                float4 _BaseMap_ST; half4 _BaseColor; float _Vida, _Habla, _Fase; float4 _Boca;
            CBUFFER_END

            struct A { float4 posOS : POSITION; float3 nOS : NORMAL; float2 uv : TEXCOORD0; };
            struct V { float4 posCS : SV_POSITION; float2 uv : TEXCOORD0; float3 posWS : TEXCOORD1; float3 nWS : TEXCOORD2; float fog : TEXCOORD3; };

            V vert(A i)
            {
                V o; VertexPositionInputs p = GetVertexPositionInputs(i.posOS.xyz);
                o.posCS = p.positionCS; o.posWS = p.positionWS; o.nWS = TransformObjectToWorldNormal(i.nOS);
                o.uv = TRANSFORM_TEX(i.uv, _BaseMap); o.fog = ComputeFogFactor(p.positionCS.z);
                return o;
            }

            half4 frag(V i) : SV_Target
            {
                float t = _Time.y + _Fase;
                float2 uv = i.uv;
                // respiración: se estira un poco hacia arriba desde el borde de abajo
                float resp = sin(t * 1.5) * 0.006 * _Vida;
                uv.y = uv.y * (1 - resp);
                // la cabeza (mitad de arriba) se balancea y se inclina despacio
                float cabeza = smoothstep(0.42, 0.85, i.uv.y);
                uv.x += (sin(t * 0.7) * 0.010 + sin(t * 1.9) * 0.002) * cabeza * _Vida;
                uv.y += sin(t * 0.53 + 1.0) * 0.004 * cabeza * _Vida;
                // hablando: la zona de la boca se estira en vertical a ritmo de sílabas
                float2 d = (i.uv - _Boca.xy) / float2(0.09, 0.05);
                float boca = saturate(1 - dot(d, d));
                uv.y += boca * _Habla * (0.5 + 0.5 * sin(t * 13.0)) * 0.012;
                half4 c = SAMPLE_TEXTURE2D(_BaseMap, sampler_BaseMap, uv) * _BaseColor;

                // luz: ambiente + principal + luces de punto (el foco del retrato)
                float3 n = normalize(i.nWS);
                half3 luz = SampleSH(n) * 0.6;
                Light lp = GetMainLight(); luz += lp.color * lp.distanceAttenuation * saturate(dot(n, lp.direction));
                #if defined(_ADDITIONAL_LIGHTS)
                InputData inputData = (InputData)0; inputData.positionWS = i.posWS; inputData.normalWS = n;
                inputData.normalizedScreenSpaceUV = GetNormalizedScreenSpaceUV(i.posCS);
                uint numLuces = GetAdditionalLightsCount();
                #if USE_CLUSTER_LIGHT_LOOP
                UNITY_LOOP for (uint li = 0; li < min(URP_FP_DIRECTIONAL_LIGHTS_COUNT, MAX_VISIBLE_LIGHTS); li++)
                { Light l = GetAdditionalLight(li, i.posWS, half4(1, 1, 1, 1)); luz += l.color * l.distanceAttenuation * l.shadowAttenuation * saturate(dot(n, l.direction)); }
                #endif
                LIGHT_LOOP_BEGIN(numLuces)
                    Light l = GetAdditionalLight(lightIndex, i.posWS, half4(1, 1, 1, 1));
                    luz += l.color * l.distanceAttenuation * l.shadowAttenuation * saturate(dot(n, l.direction));
                LIGHT_LOOP_END
                #endif
                half3 col = MixFog(c.rgb * luz, i.fog);
                return half4(col, 1);
            }
            ENDHLSL
        }
        // para que proyecte y reciba sombra y salga en la profundidad (depth priming, SSAO)
        UsePass "Universal Render Pipeline/Lit/SHADOWCASTER"
        UsePass "Universal Render Pipeline/Lit/DEPTHONLY"
        UsePass "Universal Render Pipeline/Lit/DEPTHNORMALS"
    }
    FallBack Off
}
