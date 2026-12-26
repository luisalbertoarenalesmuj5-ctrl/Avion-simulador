package com.example.data

enum class AssetCategoryFilter(val labelEs: String) {
    ALL("Todos"),
    AIRCRAFT("Aviones"),
    COCKPIT("Cabinas"),
    AIRPORT("Aeropuertos"),
    VEHICLES("Vehículos y Equipaje"),
    TEXTURES("Cielos y Texturas")
}

data class ExternalAssetResource(
    val id: String,
    val title: String,
    val source: String,
    val category: AssetCategoryFilter,
    val license: String,
    val formats: String,
    val description: String,
    val url: String,
    val isFreeVerified: Boolean = true
)

/**
 * Verified catalog of real external free 3D aviation model libraries, licenses, and formats
 * researched across Sketchfab, CGTrader, TurboSquid, Free3D, Poly Haven, OpenGameArt, Grab3D, Mint, and GitHub.
 */
object ModelSourcesCatalog {

    val resources: List<ExternalAssetResource> = listOf(
        ExternalAssetResource(
            id = "amvlab_aircraft",
            title = "Aviones comerciales, eVTOL y drones",
            source = "GitHub (amvlab/aircraft-models)",
            category = AssetCategoryFilter.AIRCRAFT,
            license = "CC BY 4.0",
            formats = "GLB / GLTF",
            description = "Repositorio open-source de aeronaves ligeras optimizadas en glTF/GLB con atribución a amvlab.",
            url = "https://github.com/amvlab/aircraft-models"
        ),
        ExternalAssetResource(
            id = "sketchfab_cockpits",
            title = "Cabinas de piloto interactivas (B737 / B777)",
            source = "Sketchfab",
            category = AssetCategoryFilter.COCKPIT,
            license = "CC-BY / Filtrar Free",
            formats = "GLB / GLTF",
            description = "Cabinas y flight decks descargables en formato GLB/GLTF con paneles e instrumentos.",
            url = "https://sketchfab.com/tags/airplane-cockpit"
        ),
        ExternalAssetResource(
            id = "sketchfab_towers",
            title = "Torres de control y aeropuertos",
            source = "Sketchfab",
            category = AssetCategoryFilter.AIRPORT,
            license = "CC-BY / Filtrar Free",
            formats = "GLB / GLTF",
            description = "Estructuras de torres de radar, terminales y pistas de aterrizaje optimizables para móvil.",
            url = "https://sketchfab.com/tags/airport-control-tower"
        ),
        ExternalAssetResource(
            id = "grab3d_airport",
            title = "Terminales, hangares y pistas modulares",
            source = "Grab3D",
            category = AssetCategoryFilter.AIRPORT,
            license = "CC0 1.0 (Dominio Público)",
            formats = "GLB / OBJ / FBX",
            description = "Kits aeroportuarios low-poly sin necesidad de cuenta ni atribución.",
            url = "https://grab3d.com"
        ),
        ExternalAssetResource(
            id = "mint_planes",
            title = "Aviones low-poly CC0 listos para juego",
            source = "Mint 3D",
            category = AssetCategoryFilter.AIRCRAFT,
            license = "CC0 1.0 (Dominio Público)",
            formats = "GLB / OBJ / FBX",
            description = "Colección gratuita con descarga directa en GLB binario para motores 3D móviles.",
            url = "https://mint.gg"
        ),
        ExternalAssetResource(
            id = "free3d_aircraft",
            title = "Boeing 737/747/787, Cessna y cabinas",
            source = "Free3D",
            category = AssetCategoryFilter.AIRCRAFT,
            license = "Gratis (verificar autor)",
            formats = "OBJ / FBX / BLEND",
            description = "Catálogo amplio de aviones comerciales, de hélice y cabinas interiores.",
            url = "https://free3d.com/3d-models/aircraft"
        ),
        ExternalAssetResource(
            id = "cgtrader_baggage",
            title = "Vehículos aeroportuarios y carros de equipaje",
            source = "CGTrader",
            category = AssetCategoryFilter.VEHICLES,
            license = "Filtrar Free",
            formats = "OBJ / FBX / GLB",
            description = "Remolcadores pushback, camiones de combustible, carros de maletas y cabinas.",
            url = "https://www.cgtrader.com/free-3d-models/airport"
        ),
        ExternalAssetResource(
            id = "turbosquid_cessna",
            title = "Cessna, aviones de entrenamiento y hangares",
            source = "TurboSquid",
            category = AssetCategoryFilter.AIRCRAFT,
            license = "Filtrar Free ($0)",
            formats = "OBJ / FBX",
            description = "Aviones ligeros Cessna, torres de control y hangares metálicos filtrando por precio $0.",
            url = "https://www.turbosquid.com/Search/3D-Models/cessna"
        ),
        ExternalAssetResource(
            id = "turbosquid_hangar",
            title = "Hangares y edificios aeroportuarios",
            source = "TurboSquid",
            category = AssetCategoryFilter.AIRPORT,
            license = "Filtrar Free ($0)",
            formats = "OBJ / FBX",
            description = "Estructuras metálicas para estacionamiento y mantenimiento de aeronaves.",
            url = "https://www.turbosquid.com/Search/3D-Models/hangar"
        ),
        ExternalAssetResource(
            id = "oga_assets",
            title = "Aviones low-poly y pistas para videojuegos",
            source = "OpenGameArt.org",
            category = AssetCategoryFilter.AIRCRAFT,
            license = "CC0 / CC-BY",
            formats = "OBJ / GLTF / BLEND",
            description = "Mallas y efectos creados por la comunidad indie para simuladores y juegos 3D.",
            url = "https://opengameart.org"
        ),
        ExternalAssetResource(
            id = "polyhaven_airfield",
            title = "HDRI de aeródromo y cielos con nubes",
            source = "Poly Haven",
            category = AssetCategoryFilter.TEXTURES,
            license = "CC0 1.0 (Dominio Público)",
            formats = "HDR / EXR",
            description = "Escenarios HDRI de pista al aire libre, cielos nublados y exteriores de hangar.",
            url = "https://polyhaven.com/hdris"
        ),
        ExternalAssetResource(
            id = "polyhaven_asphalt",
            title = "Texturas PBR de asfalto y hormigón",
            source = "Poly Haven",
            category = AssetCategoryFilter.TEXTURES,
            license = "CC0 1.0 (Dominio Público)",
            formats = "PNG / JPG PBR",
            description = "Mapas de color, normal y rugosidad para pistas de aterrizaje y plataforma.",
            url = "https://polyhaven.com/textures/asphalt"
        )
    )
}
