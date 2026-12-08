Regional Elections Addon 0.3.4 - election results and map entry point

Includes the Forge 1.20.1 SimpleChannel compile fix: registerMessage direction arguments use Optional.of(NetworkDirection.*).
Adds the "Карта выборов →" entry button to the Elections Mod election selector, reads saved presidential/parliamentary results from the main mod's world directory, and requests that directory again from the server when the map opens or the viewed country changes.
Regional/city percentages are deterministic modelled distributions derived from stored national candidate/party support, because Elections Mod 0.7.0 does not expose separate local vote tallies.
Both client and server should use the same add-on version 0.3.4.
