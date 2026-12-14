///*
// * Copyright (c) 2026, RTE (http://www.rte-france.com)
// *  This Source Code Form is subject to the terms of the Mozilla Public
// *  License, v. 2.0. If a copy of the MPL was not distributed with this
// *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
// */
//package com.farao_community.farao.gridcapa_core_cc.common.services;
//
//import com.powsybl.iidm.network.Generator;
//import com.powsybl.iidm.network.Network;
//import com.powsybl.openrao.virtualhubs.VirtualHubsConfiguration;
//import com.powsybl.openrao.virtualhubs.xml.XmlVirtualHubsConfiguration;
//import org.junit.jupiter.api.Test;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.boot.test.context.SpringBootTest;
//
//import java.io.InputStream;
//import java.nio.file.Path;
//import java.nio.file.Paths;
//
///**
// * @author Vincent Bochet {@literal <vincent.bochet at rte-france.com}
// */
//@SpringBootTest
//class PisaServiceTest {
//    @Autowired
//    private PisaService pisaService;
//
//    // TODO Write the tests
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
//}
