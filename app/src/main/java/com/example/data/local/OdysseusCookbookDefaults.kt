package com.example.data.local

import com.example.domain.model.CookbookModel

/**
 * Built-in Odysseus Cookbook catalog of public, lightweight open-weight GGUF
 * models with direct HTTPS download URLs so the app works immediately without
 * requiring manual server configuration.
 */
object OdysseusCookbookDefaults {

    val lightweightModels: List<CookbookModel> = listOf(
        CookbookModel(
            id = "smollm2-360m-instruct-q8_0",
            name = "SmolLM2 360M Instruct",
            family = "SmolLM2",
            description = "Ultra-lightweight model ideal for quick on-device testing, fast responses, and low-memory phones.",
            format = "gguf",
            quantization = "Q8_0",
            parameterCount = "360M",
            sizeBytes = 386_000_000L,
            minRamGb = 1.5,
            downloadUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/resolve/main/smollm2-360m-instruct-q8_0.gguf",
            recommended = false
        ),
        CookbookModel(
            id = "qwen2.5-0.5b-instruct-q4_k_m",
            name = "Qwen2.5 0.5B Instruct",
            family = "Qwen2.5",
            description = "Best balance of tiny footprint and multilingual quality (29+ languages) with 32K context support.",
            format = "gguf",
            quantization = "Q4_K_M",
            parameterCount = "0.5B",
            sizeBytes = 491_000_000L,
            minRamGb = 2.0,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            recommended = true
        ),
        CookbookModel(
            id = "llama-3.2-1b-instruct-q4_k_m",
            name = "Llama 3.2 1B Instruct",
            family = "Llama 3.2",
            description = "Meta's compact 1B instruction-tuned model built for crisp summaries and everyday note Q&A.",
            format = "gguf",
            quantization = "Q4_K_M",
            parameterCount = "1B",
            sizeBytes = 808_000_000L,
            minRamGb = 2.5,
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            recommended = false
        ),
        CookbookModel(
            id = "smollm2-1.7b-instruct-q4_k_m",
            name = "SmolLM2 1.7B Instruct",
            family = "SmolLM2",
            description = "Capable compact assistant tuned for instruction following, document synthesis, and study notes.",
            format = "gguf",
            quantization = "Q4_K_M",
            parameterCount = "1.7B",
            sizeBytes = 1_060_000_000L,
            minRamGb = 3.0,
            downloadUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF/resolve/main/smollm2-1.7b-instruct-q4_k_m.gguf",
            recommended = false
        ),
        CookbookModel(
            id = "qwen2.5-1.5b-instruct-q4_k_m",
            name = "Qwen2.5 1.5B Instruct",
            family = "Qwen2.5",
            description = "Strongest built-in option for research summaries, structured extraction, and cited reasoning.",
            format = "gguf",
            quantization = "Q4_K_M",
            parameterCount = "1.5B",
            sizeBytes = 1_120_000_000L,
            minRamGb = 3.5,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            recommended = true
        )
    )
}
