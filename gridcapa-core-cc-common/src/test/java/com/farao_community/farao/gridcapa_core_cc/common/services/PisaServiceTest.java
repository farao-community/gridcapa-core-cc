/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.common.services;

import com.farao_community.farao.gridcapa_core_cc.common.configuration.PisaHvdcConfiguration;
import com.powsybl.iidm.network.Generator;
import com.powsybl.iidm.network.Network;
import com.powsybl.iidm.network.regulation.RegulationMode;
import com.powsybl.openrao.virtualhubs.MarketArea;
import com.powsybl.openrao.virtualhubs.VirtualHub;
import org.assertj.core.api.Assertions;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

import java.util.List;
import java.util.Map;

/**
 * @author Vincent Bochet {@literal <vincent.bochet at rte-france.com}
 */
class PisaServiceTest {
    @InjectMocks
    private PisaService pisaService;
    @Mock
    private PisaHvdcConfiguration pisaHvdcConfiguration;

    private AutoCloseable openMocks;

    @BeforeEach
    void setUp() {
        openMocks = MockitoAnnotations.openMocks(this);
    }

    @AfterEach
    void cleanUp() throws Exception {
        openMocks.close();
    }

    private static List<VirtualHub> getVirtualHubs() {
        final MarketArea marketAreaA = new MarketArea("MA_1", "EIC_1", true, false, false, false, null, null, false, false);
        final MarketArea marketAreaB = new MarketArea("MA_2", "EIC_2", true, false, false, false, null, null, false, false);
        return List.of(
            new VirtualHub("codeA", "eicA", true, false, "XLI_OB1A", marketAreaA, "codeB", false, null, null, null),
            new VirtualHub("codeB", "eicB", true, false, "XLI_OB1B", marketAreaB, "codeA", false, null, null, null)
        );
    }

    @Test
    void getPisaGeneratorNamesAndCountriesTest() {
        Mockito.when(pisaHvdcConfiguration.getVirtualHubCodes()).thenReturn(List.of("codeA", "codeB"));
        final Network network = Network.read("network_with_virtualhubs.xiidm", getClass().getResourceAsStream("/network_with_virtualhubs.xiidm"));
        final List<VirtualHub> virtualHubs = getVirtualHubs();

        final Map<String, String> pisaGeneratorNamesAndCountries = pisaService.getPisaGeneratorNamesAndCountries(network, virtualHubs);

        Assertions.assertThat(pisaGeneratorNamesAndCountries).containsExactlyInAnyOrderEntriesOf(
            Map.of("BBE2AA1 _generator", "MA_2", "DDE3AA1 _generator", "MA_1")
        );
    }

    @Test
    void setupGeneratorsTest() {
        Mockito.when(pisaHvdcConfiguration.getVirtualHubCodes()).thenReturn(List.of("codeA", "codeB"));
        final Network network = Network.read("network_with_virtualhubs.xiidm", getClass().getResourceAsStream("/network_with_virtualhubs.xiidm"));
        final List<VirtualHub> virtualHubs = getVirtualHubs();

        final Generator generatorBe = network.getGenerator("BBE2AA1 _generator");
        final Generator generatorDe = network.getGenerator("DDE3AA1 _generator");

        assertGenerator(generatorBe, 9000.0, -9000.0, 3000.0, 0.0, 400.0);
        Assertions.assertThat(generatorBe.getVoltageRegulation()).isNull();
        assertGenerator(generatorDe, 9000.0, -9000.0, 1500.0, 0.0, 400.0);

        pisaService.setupGenerators(network, virtualHubs);

        assertGenerator(generatorBe, 22100.0, -22100.0, -123.0, 0.07800000160932541, 404.15);
        Assertions.assertThat(generatorBe.getVoltageRegulation()).isNotNull();
        Assertions.assertThat(generatorBe.getVoltageRegulation().isRegulating()).isTrue();
        Assertions.assertThat(generatorBe.getVoltageRegulation().getMode()).isEqualTo(RegulationMode.VOLTAGE);
        Assertions.assertThat(generatorBe.getVoltageRegulation().getTargetValue()).isEqualTo(404.15);
        assertGenerator(generatorDe, 22100.0, -22100.0, 123.0, 0.013399999588727951, 404.15);
    }

    private static void assertGenerator(final Generator generator, final double maxP, final double minP,
                                        final double targetP, final double targetQ, final double targetV) {
        final SoftAssertions assertions = new SoftAssertions();
        assertions.assertThat(generator).isNotNull();
        assertions.assertThat(generator.getMaxP()).isEqualTo(maxP);
        assertions.assertThat(generator.getMinP()).isEqualTo(minP);
        assertions.assertThat(generator.getTargetP()).isEqualTo(targetP);
        assertions.assertThat(generator.getLocalTargetQ()).isEqualTo(targetQ);
        assertions.assertThat(generator.getLocalTargetV()).isEqualTo(targetV);
        assertions.assertAll();
    }

    @Test
    void removeGeneratorsFromNetworkTest() {
        Mockito.when(pisaHvdcConfiguration.getVirtualHubCodes()).thenReturn(List.of("codeA", "codeB"));
        final Network network = Network.read("network_with_virtualhubs.xiidm", getClass().getResourceAsStream("/network_with_virtualhubs.xiidm"));
        final List<VirtualHub> virtualHubs = getVirtualHubs();

        Assertions.assertThat(network.getGenerator("BBE2AA1 _generator")).isNotNull();
        Assertions.assertThat(network.getGenerator("DDE3AA1 _generator")).isNotNull();

        pisaService.removeGeneratorsFromNetwork(network, virtualHubs);

        Assertions.assertThat(network.getGenerator("BBE2AA1 _generator")).isNull();
        Assertions.assertThat(network.getGenerator("DDE3AA1 _generator")).isNull();
    }

    // TODO Write the tests
//    @Test
//    void test() {
//        final InputStream virtualHubsInputStream = getClass().getResourceAsStream("/DO_NOT_COMMIT_-_PISA/20261003-F327-v1-17XTSO-CS------W-to-22XCORESO------S.xml");
//        final VirtualHubsConfiguration virtualHubsConfiguration = XmlVirtualHubsConfiguration.importConfiguration(virtualHubsInputStream);
//
//        final String networkFile = "/DO_NOT_COMMIT_-_PISA/20261003_0030_2D6_UX0.uct";
//        final Path pathToNetworkFile = Paths.get(getClass().getResource(networkFile).getPath());
//        final Network network = ucteNetworkImporter.loadNetwork(pathToNetworkFile, virtualHubsConfiguration);
//
//        final Generator ipiGi11Generator = network.getGenerator("IPI_GI11_generator");
//        final Generator ipiGi12Generator = network.getGenerator("IPI_GI12_generator");
//        final Generator fgIle12Generator = network.getGenerator("FG.ILE12_generator");
//        final Generator fgIle14Generator = network.getGenerator("FG.ILE14_generator");
//        assertNotNull(ipiGi11Generator);
//        assertNotNull(ipiGi12Generator);
//        assertNotNull(fgIle12Generator);
//        assertNotNull(fgIle14Generator);
//        assertEquals(ipiGi11Generator.getTargetP(), -fgIle14Generator.getTargetP(), 1e-3);
//        assertEquals(ipiGi12Generator.getTargetP(), -fgIle12Generator.getTargetP(), 1e-3);
//        assertEquals(ipiGi12Generator.getTargetP(), ipiGi11Generator.getTargetP(), 1e-3);
//
//        fileExporterHelper.applyWorkaround(network, virtualHubsConfiguration);
//
//        assertNull(network.getGenerator("IPI_GI11_generator"));
//        assertNull(network.getGenerator("IPI_GI12_generator"));
//        assertNull(network.getGenerator("FG.ILE12_generator"));
//        assertNull(network.getGenerator("FG.ILE14_generator"));
//    }
}
