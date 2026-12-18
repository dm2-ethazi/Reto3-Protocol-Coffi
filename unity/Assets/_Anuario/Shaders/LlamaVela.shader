// Llama de vela barata: cada llama es un quad diminuto (2 mm) en la malla de las velas; el vertex shader lo
// convierte en un billboard del tamano de la llama y lo hace oscilar, estirarse y balancearse con el tiempo.
// Sin luz propia: el grupo de velas comparte una luz con ParpadeoLuz.
Shader "Anuario/LlamaVela"
{
    Properties
    {
        _Color ("Color", Color) = (1, 0.55, 0.15, 1)
        _Tamano ("Tamano (m)", Float) = 0.05
        _Intensidad ("Intensidad", Float) = 3
    }
    SubShader
    {
        Tags { "RenderType" = "Transparent" "Queue" = "Transparent" "RenderPipeline" = "UniversalPipeline" "IgnoreProjector" = "True" }
        Pass
        {
            Name "Llama"
            Tags { "LightMode" = "UniversalForward" }
            Blend One One
            ZWrite Off
            Cull Off

            HLSLPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Core.hlsl"

            CBUFFER_START(UnityPerMaterial)
                half4 _Color;
                float _Tamano;
                float _Intensidad;
            CBUFFER_END

            struct Atributos { float4 posicion : POSITION; float2 uv : TEXCOORD0; };
            struct Varyings { float4 posicion : SV_POSITION; float2 uv : TEXCOORD0; };

            Varyings vert(Atributos i)
            {
                Varyings o;
                float3 mundo = TransformObjectToWorld(i.posicion.xyz);
                float2 c = i.uv - float2(0.5, 0.0);
                float t = _Time.y;
                float semilla = frac(sin(dot(floor(mundo.xz * 50.0), float2(12.9898, 78.233))) * 43758.5453);
                float alto = _Tamano * (1.6 + 0.3 * sin(t * 9.0 + semilla * 30.0) + 0.15 * sin(t * 23.0 + semilla * 11.0));
                float balanceo = (0.35 * sin(t * 4.0 + semilla * 20.0) + 0.15 * sin(t * 13.0 + semilla * 7.0)) * i.uv.y * i.uv.y;
                float3 derecha = UNITY_MATRIX_V[0].xyz;
                float3 p = mundo + derecha * ((c.x * 0.6 + balanceo * 0.25) * _Tamano) + float3(0, 1, 0) * (i.uv.y * alto);
                o.posicion = TransformWorldToHClip(p);
                o.uv = i.uv;
                return o;
            }

            half4 frag(Varyings i) : SV_Target
            {
                float y = i.uv.y;
                float ancho = 1.1 * sqrt(saturate(y * 1.2)) * saturate(1.0 - y) + 0.02;
                float d = abs(i.uv.x - 0.5) * 2.0 / ancho;
                float a = saturate(1.0 - d) * saturate(y * 8.0) * saturate((1.0 - y) * 2.0);
                half3 nucleo = half3(1.0, 0.95, 0.75);
                half3 col = lerp(_Color.rgb, nucleo, saturate(1.0 - d * 1.4) * saturate(1.0 - y * 1.6));
                return half4(col * a * _Intensidad, a);
            }
            ENDHLSL
        }
    }
}
