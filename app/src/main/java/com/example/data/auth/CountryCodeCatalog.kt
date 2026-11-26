package com.example.data.auth

data class CountryCodeOption(
    val iso: String,
    val name: String,
    val dialCode: String,
    val flag: String
)

object CountryCodeCatalog {
    val all: List<CountryCodeOption> = listOf(
        CountryCodeOption("IN", "India", "+91", "\uD83C\uDDEE\uD83C\uDDF3"),
        CountryCodeOption("US", "United States", "+1", "\uD83C\uDDFA\uD83C\uDDF8"),
        CountryCodeOption("GB", "United Kingdom", "+44", "\uD83C\uDDEC\uD83C\uDDE7"),
        CountryCodeOption("AE", "United Arab Emirates", "+971", "\uD83C\uDDE6\uD83C\uDDEA"),
        CountryCodeOption("SA", "Saudi Arabia", "+966", "\uD83C\uDDF8\uD83C\uDDE6"),
        CountryCodeOption("CA", "Canada", "+1", "\uD83C\uDDE8\uD83C\uDDE6"),
        CountryCodeOption("AU", "Australia", "+61", "\uD83C\uDDE6\uD83C\uDDFA"),
        CountryCodeOption("DE", "Germany", "+49", "\uD83C\uDDE9\uD83C\uDDEA"),
        CountryCodeOption("FR", "France", "+33", "\uD83C\uDDEB\uD83C\uDDF7"),
        CountryCodeOption("SG", "Singapore", "+65", "\uD83C\uDDF8\uD83C\uDDEC"),
        CountryCodeOption("MY", "Malaysia", "+60", "\uD83C\uDDF2\uD83C\uDDFE"),
        CountryCodeOption("QA", "Qatar", "+974", "\uD83C\uDDF6\uD83C\uDDE6"),
        CountryCodeOption("OM", "Oman", "+968", "\uD83C\uDDF4\uD83C\uDDF2"),
        CountryCodeOption("KW", "Kuwait", "+965", "\uD83C\uDDF0\uD83C\uDDFC"),
        CountryCodeOption("BH", "Bahrain", "+973", "\uD83C\uDDE7\uD83C\uDDED"),
        CountryCodeOption("PK", "Pakistan", "+92", "\uD83C\uDDF5\uD83C\uDDF0"),
        CountryCodeOption("BD", "Bangladesh", "+880", "\uD83C\uDDE7\uD83C\uDDE9"),
        CountryCodeOption("NP", "Nepal", "+977", "\uD83C\uDDF3\uD83C\uDDF5"),
        CountryCodeOption("LK", "Sri Lanka", "+94", "\uD83C\uDDF1\uD83C\uDDF0"),
        CountryCodeOption("PH", "Philippines", "+63", "\uD83C\uDDF5\uD83C\uDDED"),
        CountryCodeOption("ID", "Indonesia", "+62", "\uD83C\uDDEE\uD83C\uDDE9"),
        CountryCodeOption("VN", "Vietnam", "+84", "\uD83C\uDDFB\uD83C\uDDF3"),
        CountryCodeOption("TH", "Thailand", "+66", "\uD83C\uDDF9\uD83C\uDDED"),
        CountryCodeOption("JP", "Japan", "+81", "\uD83C\uDDEF\uD83C\uDDF5"),
        CountryCodeOption("KR", "South Korea", "+82", "\uD83C\uDDF0\uD83C\uDDF7"),
        CountryCodeOption("CN", "China", "+86", "\uD83C\uDDE8\uD83C\uDDF3"),
        CountryCodeOption("ZA", "South Africa", "+27", "\uD83C\uDDFF\uD83C\uDDE6"),
        CountryCodeOption("NG", "Nigeria", "+234", "\uD83C\uDDF3\uD83C\uDDEC"),
        CountryCodeOption("KE", "Kenya", "+254", "\uD83C\uDDF0\uD83C\uDDEA"),
        CountryCodeOption("EG", "Egypt", "+20", "\uD83C\uDDEA\uD83C\uDDEC"),
        CountryCodeOption("GH", "Ghana", "+233", "\uD83C\uDDEC\uD83C\uDDED"),
        CountryCodeOption("BR", "Brazil", "+55", "\uD83C\uDDE7\uD83C\uDDF7"),
        CountryCodeOption("MX", "Mexico", "+52", "\uD83C\uDDF2\uD83C\uDDFD"),
        CountryCodeOption("ES", "Spain", "+34", "\uD83C\uDDEA\uD83C\uDDF8"),
        CountryCodeOption("IT", "Italy", "+39", "\uD83C\uDDEE\uD83C\uDDF9"),
        CountryCodeOption("NL", "Netherlands", "+31", "\uD83C\uDDF3\uD83C\uDDF1"),
        CountryCodeOption("CH", "Switzerland", "+41", "\uD83C\uDDE8\uD83C\uDDED"),
        CountryCodeOption("SE", "Sweden", "+46", "\uD83C\uDDF8\uD83C\uDDEA"),
        CountryCodeOption("IE", "Ireland", "+353", "\uD83C\uDDEE\uD83C\uDDEA"),
        CountryCodeOption("NZ", "New Zealand", "+64", "\uD83C\uDDF3\uD83C\uDDFF"),
        CountryCodeOption("TR", "Turkey", "+90", "\uD83C\uDDF9\uD83C\uDDF7"),
        CountryCodeOption("PL", "Poland", "+48", "\uD83C\uDDF5\uD83C\uDDF1")
    )

    val defaultCountry: CountryCodeOption = all.first()

    fun findByIso(iso: String): CountryCodeOption {
        return all.firstOrNull { it.iso.equals(iso, ignoreCase = true) } ?: defaultCountry
    }
}
