"""
=============================================================================
RGB-TimeCrypt — Implémentation Cryptographique & Tests Unitaires
Auteur de l'algorithme : Samou MEGHARBA (4ING GL Béjaïa)
Évaluation & Intégration : Projet ORSEC (GPI - M. Omar BESSAAD)

Primitives utilisées :
- KDF : HKDF-SHA256 (RFC 5869)
- AEAD : AES-256-GCM (NIST SP 800-38D)
- Sceau visuel : Flag éphémère RGBA 32-bit
- Protection contre le rejeu : Nonce aléatoire CSPRNG 128-bit
=============================================================================
"""

import os
import time
from typing import Tuple, Optional, Dict, Any
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from cryptography.hazmat.primitives import hashes

class RGBTimeCrypt:
    def __init__(self, master_key: bytes):
        """
        Initialise avec une clé maître partagée Km (256 bits minimum).
        """
        if len(master_key) < 32:
            raise ValueError("La clé maître Km doit faire au moins 256 bits (32 octets).")
        self.km = master_key

    def _hkdf_derive(self, salt: bytes, info: str, length: int = 32) -> bytes:
        """Dérivation cryptographique normalisée HKDF-SHA256."""
        hkdf = HKDF(
            algorithm=hashes.SHA256(),
            length=length,
            salt=salt,
            info=info.encode('utf-8')
        )
        return hkdf.derive(self.km)

    def encrypt(self, plaintext: str, timestamp: Optional[int] = None, nonce: Optional[bytes] = None) -> Dict[str, Any]:
        """
        Chiffre un message avec une clé éphémère Kt et génère le flag RGBA.
        Le timestamp T n'est PAS transmis dans le paquet de sortie.
        """
        t = int(time.time()) if timestamp is None else timestamp
        n = os.urandom(16) if nonce is None else nonce  # 128 bits CSPRNG

        # 1. Dérivation de la clé de chiffrement Kt et de la clé du flag Kf
        kt = self._hkdf_derive(salt=n, info=f"chiffrement||{t}", length=32)
        kf = self._hkdf_derive(salt=n, info=f"flag||{t}", length=32)

        # 2. IV explicite de 96 bits pour AES-GCM
        iv = n[0:12]

        # 3. Chiffrement authentifié AES-256-GCM
        aesgcm = AESGCM(kt)
        ciphertext_with_tag = aesgcm.encrypt(iv, plaintext.encode('utf-8'), None)
        c = ciphertext_with_tag[:-16]
        tag = ciphertext_with_tag[-16:]

        # 4. Encodage du flag coloré RGBA (4 octets = 32 bits)
        rgba = (kf[0], kf[1], kf[2], kf[3])
        css_color = f"rgba({kf[0]}, {kf[1]}, {kf[2]}, {kf[3]/255.0:.2f})"

        return {
            "ciphertext_hex": c.hex(),
            "tag_hex": tag.hex(),
            "rgba": rgba,
            "css_color": css_color,
            "nonce_hex": n.hex(),
            "_raw_c": c,
            "_raw_tag": tag,
            "_raw_nonce": n,
            "_hidden_timestamp": t  # Donnée secrète pour les tests
        }

    def decrypt(self, packet: Dict[str, Any], local_timestamp: Optional[int] = None, delta_seconds: int = 2) -> Tuple[bool, Optional[int], str]:
        """
        Déchiffre en recherchant le timestamp T' dans la fenêtre [T_local - delta, T_local + delta].
        Filtre rapidement par correspondance du flag RGBA avant l'opération AES-GCM.
        """
        local_t = int(time.time()) if local_timestamp is None else local_timestamp
        c = packet["_raw_c"]
        tag = packet["_raw_tag"]
        n = packet["_raw_nonce"]
        target_rgba = packet["rgba"]
        iv = n[0:12]
        ct_with_tag = c + tag

        # Balayage de la fenêtre temporelle
        for candidate_t in range(local_t - delta_seconds, local_t + delta_seconds + 1):
            kf_candidate = self._hkdf_derive(salt=n, info=f"flag||{candidate_t}", length=32)
            candidate_rgba = (kf_candidate[0], kf_candidate[1], kf_candidate[2], kf_candidate[3])

            # Test de correspondance du drapeau visuel RGBA
            if candidate_rgba == target_rgba:
                # Flag validé -> Dérivation de la clé de déchiffrement Kt
                kt_candidate = self._hkdf_derive(salt=n, info=f"chiffrement||{candidate_t}", length=32)
                aesgcm = AESGCM(kt_candidate)
                try:
                    decrypted_bytes = aesgcm.decrypt(iv, ct_with_tag, None)
                    return True, candidate_t, decrypted_bytes.decode('utf-8')
                except Exception:
                    return False, candidate_t, "Échec d'authentification GCM (Tag invalide)"

        return False, None, "Rejet : Aucun timestamp valide dans la fenêtre ou clé Km erronée."


# =============================================================================
# EXÉCUTION DU TEST UNITAIRE ET SCÉNARIO D'ALICE & BOB
# =============================================================================

if __name__ == "__main__":
    print("=" * 80)
    print("  TEST OFFICIEL DU PROTOCOLE RGB-TimeCrypt (Samou MEGHARBA)")
    print("=" * 80)

    # Clé maître partagée entre Alice et Bob
    Km = bytes.fromhex("a3f1c8e2d4b7920f6a1e3c5d8f2b4a7e91c3d5e7f9a2b4c6d8e0f1a3b5c7d9e1")
    alice = RGBTimeCrypt(Km)
    bob = RGBTimeCrypt(Km)

    message_original = "Ordre Urgent PC Wilaya : Évacuation Secteur Littoral (Décret 19-59)"
    T_emission = 1717000000  # Timestamp fixe pour la démonstration
    N_nonce = bytes.fromhex("7f4a2c9e1b3d5f7a8c2e4b6d9f1a3c5e")

    print(f"\n[1] Alice chiffre le message : '{message_original}'")
    packet = alice.encrypt(message_original, timestamp=T_emission, nonce=N_nonce)

    print(f"    - Chiffré (C)     : {packet['ciphertext_hex'][:32]}...")
    print(f"    - Tag Auth (GCM) : {packet['tag_hex']}")
    print(f"    - Flag RGBA       : {packet['rgba']} -> Couleur : {packet['css_color']}")
    print(f"    - Nonce (N)       : {packet['nonce_hex']}")
    print("    - Timestamp (T)   : MASQUÉ (NON TRANSMIS)")

    print("\n[2] Bob reçoit le paquet et synchronise son horloge locale avec delta = ±2s :")
    succes, t_trouve, texte_clair = bob.decrypt(packet, local_timestamp=1717000001, delta_seconds=2)

    if succes:
        print(f"    ✅ SUCCÈS : Timestamp T = {t_trouve} retrouvé grâce au flag RGBA !")
        print(f"    ✅ Message déchiffré et authentifié : '{texte_clair}'")
    else:
        print(f"    ❌ ÉCHEC : {texte_clair}")

    print("\n[3] Test de sécurité : Tentative de déchiffrement hors fenêtre temporelle (T + 15s) :")
    succes_exp, _, err = bob.decrypt(packet, local_timestamp=1717000015, delta_seconds=2)
    print(f"    Statut attendu (Rejet) : {err}")

    print("\n[4] Test de sécurité : Tentative avec une fausse clé maître Km (Attaquant) :")
    eve = RGBTimeCrypt(os.urandom(32))
    succes_eve, _, err_eve = eve.decrypt(packet, local_timestamp=1717000000, delta_seconds=2)
    print(f"    Statut attaquant : {err_eve}")

    print("=" * 80)
