"""Testes das regras de aprovação e dos trajetos: python3 -m unittest discover scripts/desempenho"""
import copy
import pathlib
import tempfile
import unittest

import conferir
import rotas

SAMPLE = {"pss": 40.0, "java": 11.8, "nativo": 17.5, "threads": 40, "telas": 1}
STABLE = {"trajeto": [dict(SAMPLE) for _ in range(6)], "ciclos": [dict(SAMPLE) for _ in range(4)],
          "mapa": [dict(SAMPLE) for _ in range(4)]}


def leaking(phase, key, step):
    memory = copy.deepcopy(STABLE)
    for turn, sample in enumerate(memory[phase]):
        sample[key] += turn * step
    return conferir.check_memory(memory)[1]


class MemoryTest(unittest.TestCase):
    def test_estavel_passa(self):
        self.assertEqual([], conferir.check_memory(STABLE)[1])

    def test_crescimento_reprova(self):
        for phase, key, step in [("trajeto", "java", 0.4), ("ciclos", "java", 0.2), ("ciclos", "nativo", 0.3), ("ciclos", "threads", 2),
                                 ("mapa", "java", 0.2)]:
            with self.subTest(phase=phase, key=key):
                self.assertTrue(leaking(phase, key, step))

    def test_leitura_isolada_nao_reprova(self):
        memory = copy.deepcopy(STABLE)
        memory["trajeto"][5]["java"] += 1
        self.assertEqual([], conferir.check_memory(memory)[1])

    def test_total_acima_do_limite_reprova(self):
        for key, limit in conferir.MAX_MB.items():
            with self.subTest(key=key):
                memory = {phase: [{**sample, key: limit + 1} for sample in samples] for phase, samples in STABLE.items()}
                self.assertEqual(1, len(conferir.check_memory(memory)[1]))

    def test_threads_demais_reprovam(self):
        memory = copy.deepcopy(STABLE)
        for sample in memory["ciclos"]:
            sample["threads"] = 73
        self.assertEqual(1, len(conferir.check_memory(memory)[1]))

    def test_tela_presa_reprova(self):
        memory = copy.deepcopy(STABLE)
        memory["ciclos"][-1]["telas"] = 2
        self.assertEqual(1, len(conferir.check_memory(memory)[1]))


class CpuTest(unittest.TestCase):
    @staticmethod
    def warnings(new):
        old = {"tela": [10.0, 14.0], "fundo": [4.0, 4.2]}
        return conferir.check_cpu({"anterior": old, "novo": new})[1]

    def test_so_piora_grande_avisa(self):
        self.assertEqual([], self.warnings({"tela": [12.5, 20.0], "fundo": [4.4, 4.5]}))
        self.assertEqual(1, len(self.warnings({"tela": [14.0, 13.5], "fundo": [4.4, 4.5]})))

    def test_sem_versao_anterior_nao_compara(self):
        self.assertEqual(([], []), conferir.check_cpu({"novo": {"tela": [10.0], "fundo": [4.0]}}))


class RoutesTest(unittest.TestCase):
    def test_trajeto_liga_radares_vizinhos(self):
        rows = [f"-46.0,{-23.0 + 0.004 * i:.5f},Radar Fixo@60" for i in range(40)]
        with tempfile.NamedTemporaryFile("w", suffix=".csv") as file:
            file.write("# crédito\n" + "\n".join(rows) + "\n-46.0,-23.0,Lombada\n")
            file.flush()
            lines = rotas.build(file.name).splitlines()
        self.assertEqual(1, len(lines))
        self.assertEqual(rotas.STOPS * 2, len(lines[0].split()))


if __name__ == "__main__":
    unittest.main()
