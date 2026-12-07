/*
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.app.preprocessing;

import com.farao_community.farao.gridcapa_core_cc.api.exception.CoreCCInternalException;
import com.farao_community.farao.gridcapa_core_cc.api.exception.CoreCCInvalidDataException;
import com.farao_community.farao.gridcapa_core_cc.api.resource.HourlyRaoRequest;
import com.farao_community.farao.gridcapa_core_cc.api.resource.HourlyRaoResult;
import com.farao_community.farao.gridcapa_core_cc.api.resource.InternalCoreCCRequest;
import com.farao_community.farao.gridcapa_core_cc.app.domain.CoreCCTaskParameters;
import com.farao_community.farao.gridcapa_core_cc.app.entities.CgmsAndXmlHeader;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_request.RequestMessage;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_response.Header;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_response.Reply;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_response.ResponseMessage;
import com.farao_community.farao.gridcapa_core_cc.app.services.FileImporter;
import com.farao_community.farao.gridcapa_core_cc.app.util.CoreNetworkImporterWrapper;
import com.farao_community.farao.gridcapa_core_cc.app.util.NamingRules;
import com.farao_community.farao.minio_adapter.starter.MinioAdapter;
import com.powsybl.iidm.network.Network;
import com.powsybl.openrao.data.crac.api.CracCreationContext;
import com.powsybl.openrao.data.crac.api.RaUsageLimits;
import com.powsybl.openrao.data.crac.api.parameters.CracCreationParameters;
import com.powsybl.openrao.data.crac.io.fbconstraint.parameters.FbConstraintCracCreationParameters;
import com.powsybl.openrao.virtualhubs.VirtualHubsConfiguration;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.Marshaller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.threeten.extra.Interval;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import java.io.*;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * @author Mohamed BenRejeb {@literal <mohamed.ben-rejeb at rte-france.com>}
 */
@Service
public class CoreCCPreProcessService {
    private static final Logger LOGGER = LoggerFactory.getLogger(CoreCCPreProcessService.class);
    private static final String S_HOURLY_RAO_RESULTS_S = "%s/hourly_rao_results";
    private static final String XIIDM_EXPORT_FORMAT = "XIIDM";
    private static final String XIIDM_EXTENSION = ".xiidm";
    private static final String UCT_EXTENSION = ".uct";
    private static final String JSON_CRAC_PROVIDER = "JSON";
    private static final String MAX_CRA = "Max_cRA_";
    private static final String MAX_PST_CRA = "Max_PST_cRA_";
    private static final String MAX_TOPO_CRA = "Max_Topo_cRA_";

    private final Logger businessLogger;
    private final MinioAdapter minioAdapter;
    private final RaoParametersService raoParametersService;
    private final FileImporter fileImporter;
    //    private final CracUploadService cracUploadService;
    private static final String GENERAL_ERROR = "Error occurred while trying to import inputs at timestamp: %s. Origin cause : %s";

    public CoreCCPreProcessService(Logger businessLogger,
                                   MinioAdapter minioAdapter,
                                   RaoParametersService raoParametersService,
                                   FileImporter fileImporter) {
//                                   CracUploadService cracUploadService) {
        this.businessLogger = businessLogger;
        this.minioAdapter = minioAdapter;
        this.raoParametersService = raoParametersService;
        this.fileImporter = fileImporter;
//        this.cracUploadService = cracUploadService;
    }

    public void initializeTaskFromAutomatedLaunch(InternalCoreCCRequest coreCCRequest) {
        splitRaoRequest(coreCCRequest);
    }

    /**
     * RaoRequest contains the following data:
     * - timeIntervals, correlation ID used for sanity checks
     * - the list of hourly timestamps for which a RAO needs to be computed. That's why we check if coreCCRequest's timestamp
     * matches one of the list's timestamps.
     * - specific RAO parameters to be overloaded.
     */
    private void splitRaoRequest(InternalCoreCCRequest coreCCRequest) {
        String destinationKey = NamingRules.getDestinationKey(coreCCRequest.getTimestamp());
        String destinationPath = generateResultDestinationPath(destinationKey);
        CoreCCTaskParameters parameters = new CoreCCTaskParameters(coreCCRequest.getParameters());
        logCoreCCParameters(coreCCRequest, parameters);
        RequestMessage raoRequestMessage = fileImporter.importRaoRequest(coreCCRequest.getRaoRequest());
        coreCCRequest.setTimeInterval(raoRequestMessage.getPayload().getRequestItems().getTimeInterval());
        coreCCRequest.setCorrelationId(raoRequestMessage.getHeader().getCorrelationID());
        VirtualHubsConfiguration virtualHubsConfiguration = fileImporter.importVirtualHubs(coreCCRequest.getVirtualHub());
        String raoParametersFileUrl = raoParametersService.uploadJsonRaoParameters(raoRequestMessage, virtualHubsConfiguration, destinationKey);
        CgmsAndXmlHeader cgmsAndXmlHeader = fileImporter.importCgmsZip(coreCCRequest.getCgm());
        CgmsAndXmlHeader dcCgmsAndXmlHeader = coreCCRequest.getDcCgm() != null ? fileImporter.importCgmsZip(coreCCRequest.getDcCgm()) : null;
        if (!Interval.parse(raoRequestMessage.getPayload().getRequestItems().getTimeInterval()).equals(Interval.parse(cgmsAndXmlHeader.getXmlHeader().getPayload().getResponseItems().getTimeInterval()))) {
            throw new CoreCCInvalidDataException("RaoRequest and CGM header time intervals don't match");
        }

        AtomicReference<HourlyRaoRequest> raoRequest = new AtomicReference<>();
        AtomicReference<HourlyRaoResult> raoResult = new AtomicReference<>();
        // Looping through all raoRequest items. Only item matching coreCCRequest's timestamp will set raoRequest
        raoRequestMessage.getPayload().getRequestItems().getRequestItem().forEach(requestItem -> {
            Instant utcInstant = Interval.parse(requestItem.getTimeInterval()).getStart();
            if (Interval.parse(requestItem.getTimeInterval()).contains(coreCCRequest.getTimestamp().toInstant())) {
                LOGGER.info("CoreCCRequest timestamp : {} matched raoRequest timestamp : {}", coreCCRequest.getTimestamp(), utcInstant);
                sendRaoRequestAcknowledgment(coreCCRequest, NamingRules.getAckDestinationKey(coreCCRequest.getTimestamp()), raoRequestMessage);
                try {
                    final Path cgmPath = resolveCgmPath(dcCgmsAndXmlHeader, utcInstant, cgmsAndXmlHeader, parameters);
                    Network network = convertNetworkToIidm(cgmPath);
                    String networkFileUrl = uploadIidmNetwork(destinationKey, cgmPath, network, cgmPath.toFile().getName(), utcInstant);
                    String jsonCracFileUrl = uploadJsonCrac(raoRequestMessage, coreCCRequest, destinationKey, utcInstant, network, virtualHubsConfiguration);
//                    String jsonCracFileUrl = uploadJsonCrac(coreCCRequest, destinationKey, utcInstant, network, virtualHubsConfiguration);
                    raoRequest.set(new HourlyRaoRequest(minioAdapter, utcInstant.toString(), networkFileUrl, jsonCracFileUrl,
                            coreCCRequest.getRefProg().getUrl(),
                            coreCCRequest.getVirtualHub().getUrl(),
                            coreCCRequest.getGlsk().getUrl(),
                            raoParametersFileUrl, destinationPath));
                } catch (Exception e) {
                    raoRequest.set(new HourlyRaoRequest(minioAdapter, utcInstant.toString(), null, null, null, null, null, null, destinationPath));
                    String errorMessage = String.format(GENERAL_ERROR, utcInstant, e.getMessage());
                    LOGGER.error(errorMessage);
                    raoResult.set(new HourlyRaoResult(utcInstant.toString()));
                    raoResult.get().setErrorCode(HourlyRaoResult.ErrorCode.TS_PREPROCESSING_FAILURE);
                    raoResult.get().setErrorMessage(errorMessage);
                    raoResult.get().setStatus(HourlyRaoResult.Status.FAILURE);
                }
            }
        });
        if (Objects.isNull(raoRequest.get())) {
            String message = "Missing raoRequest";
            raoRequest.set(new HourlyRaoRequest(minioAdapter, null, null, null, null, null, null, null, destinationPath));
            LOGGER.error(message);
            businessLogger.error("Timestamp not included in RAO request for this business date.");
            raoResult.set(new HourlyRaoResult(null));
            raoResult.get().setErrorCode(HourlyRaoResult.ErrorCode.TS_PREPROCESSING_FAILURE);
            raoResult.get().setErrorMessage(message);
            raoResult.get().setStatus(HourlyRaoResult.Status.FAILURE);
        }
        coreCCRequest.setHourlyRaoRequest(raoRequest.get());
        coreCCRequest.setHourlyRaoResult(raoResult.get());
    }

    void logCoreCCParameters(final InternalCoreCCRequest coreCCRequest,
                             final CoreCCTaskParameters parameters) {
        final String loggedParameters = String.format("Core CC task parameters : '%s'", parameters.toJsonString());
        if (coreCCRequest.getParameters().stream().anyMatch(p -> !Objects.equals(p.getValue(), p.getDefaultValue()))) {
            businessLogger.warn(loggedParameters);
        } else {
            businessLogger.info(loggedParameters);
        }
    }

    Path resolveCgmPath(final CgmsAndXmlHeader dcCgmsPaths,
                        final Instant utcInstant,
                        final CgmsAndXmlHeader cgmsAndXmlHeader,
                        final CoreCCTaskParameters parameters) {
        final Path cgmPath;
        if (parameters.isUseDcCgmInput()) {
            if (dcCgmsPaths != null && dcCgmsPaths.getNetworkPath(utcInstant) != null) {
                cgmPath = dcCgmsPaths.getNetworkPath(utcInstant);
            } else {
                businessLogger.warn("DC_CGM not available, using CGM input instead.");
                cgmPath = cgmsAndXmlHeader.getNetworkPath(utcInstant);
            }
        } else {
            cgmPath = cgmsAndXmlHeader.getNetworkPath(utcInstant);
        }
        return cgmPath;
    }

    private String generateResultDestinationPath(String destinationKey) {
        return String.format(S_HOURLY_RAO_RESULTS_S, destinationKey);
    }

    private Network convertNetworkToIidm(Path cgmPath) {
        return CoreNetworkImporterWrapper.loadNetwork(cgmPath);
    }

    private String uploadIidmNetwork(String destinationKey,
                                     Path cgmPath,
                                     Network network,
                                     String cgmFileName,
                                     Instant utcInstant) {
        String iidmFileName = cgmFileName.replaceAll("(?i)" + UCT_EXTENSION, XIIDM_EXTENSION);
        Path iidmTmpPath = Paths.get(cgmPath.toString().replace(cgmFileName, iidmFileName)); //NOSONAR
        network.write(XIIDM_EXPORT_FORMAT, null, iidmTmpPath);
        String iidmNetworkDestinationPath = String.format(NamingRules.S_INPUTS_NETWORKS_S, destinationKey, NamingRules.UTC_HOURLY_NAME_FORMATTER.format(utcInstant).concat(NamingRules.IIDM_EXTENSION));
        try (FileInputStream iidmNetworkInputStream = new FileInputStream(iidmTmpPath.toString())) { //NOSONAR
            minioAdapter.uploadArtifact(iidmNetworkDestinationPath, iidmNetworkInputStream);
        } catch (Exception e) {
            throw new CoreCCInternalException("IIDM network could not be uploaded to minio", e);
        }
        return iidmNetworkDestinationPath;
    }

    public String uploadJsonCrac(RequestMessage raoRequestMessage,
                                 InternalCoreCCRequest coreCCRequest,
                                 String destinationKey,
                                 Instant utcInstant,
                                 Network network,
                                 VirtualHubsConfiguration virtualHubsConfiguration) {
        CracCreationParameters cracCreationParameters = fileImporter.getCimCracCreationParameters();
        // Update Crac Parameters with RaoRequest input parameters
        updateCracCreationParametersFromRequest(raoRequestMessage, cracCreationParameters);
        cracCreationParameters.addExtension(FbConstraintCracCreationParameters.class, new FbConstraintCracCreationParameters());

        CracCreationContext cracCreationContext = fileImporter.importCracWithCreationParameters(cracCreationParameters,
                coreCCRequest.getCbcora().getUrl(),
                OffsetDateTime.parse(utcInstant.toString()),
                network,
                virtualHubsConfiguration);

        try (ByteArrayOutputStream cracByteArrayOutputStream = new ByteArrayOutputStream()) {
            cracCreationContext.getCrac().write(JSON_CRAC_PROVIDER, cracByteArrayOutputStream);
            String jsonCracFilePath = String.format(NamingRules.S_INPUTS_CRACS_S, destinationKey, NamingRules.UTC_HOURLY_NAME_FORMATTER.format(utcInstant).concat(NamingRules.JSON_EXTENSION));
            uploadCracJsonToMinio(cracByteArrayOutputStream, jsonCracFilePath);
            return jsonCracFilePath;
        } catch (Exception e) {
            throw new CoreCCInternalException(String.format("Exception occurred while importing CRAC file: %s", coreCCRequest.getCbcora().getFilename()), e);
        }
    }

    private void updateCracCreationParametersFromRequest(RequestMessage raoRequestMessage,
                                                         CracCreationParameters cracCreationParameters) {
        final Map<String, Integer> maxRaPerTsoRequest = new HashMap<>();
        final Map<String, Integer> maxPstPerTsoRequest = new HashMap<>();
        final Map<String, Integer> maxTopoPerTsoRequest = new HashMap<>();

        raoRequestMessage.getHeader()
                .getProperty()
                .forEach(property -> {
                    String propertyName = property.getName();
                    int propNameLength = propertyName.length();
                    String countryName = property.getName().substring(propNameLength - 2, propNameLength);
                    if (property.getName().startsWith(MAX_PST_CRA)) {
                        maxPstPerTsoRequest.put(countryName, Integer.parseInt(property.getValue()));
                    } else if (property.getName().startsWith(MAX_TOPO_CRA)) {
                        maxTopoPerTsoRequest.put(countryName, Integer.parseInt(property.getValue()));
                    } else if (property.getName().startsWith(MAX_CRA)) {
                        maxRaPerTsoRequest.put(countryName, Integer.parseInt(property.getValue()));
                    }
                });
        RaUsageLimits raUsageLimits = new RaUsageLimits();
        raUsageLimits.setMaxRaPerTso(maxRaPerTsoRequest);
        raUsageLimits.setMaxPstPerTso(maxPstPerTsoRequest);
        raUsageLimits.setMaxTopoPerTso(maxTopoPerTsoRequest);
        cracCreationParameters.addRaUsageLimitsForInstant("curative", raUsageLimits);
    }

    private void uploadCracJsonToMinio(ByteArrayOutputStream cracByteArrayOutputStream,
                                       String jsonCracFilePath) {
        try (InputStream is = new ByteArrayInputStream(cracByteArrayOutputStream.toByteArray())) {
            minioAdapter.uploadArtifact(jsonCracFilePath, is);
        } catch (Exception e) {
            throw new CoreCCInternalException("Crac JSON file could not be uploaded to minio", e);
        }
    }

    private void sendRaoRequestAcknowledgment(InternalCoreCCRequest coreCCRequest,
                                              String destinationKey,
                                              RequestMessage receivedRequestMessage) {
        ResponseMessage responseMessage = buildRaoRequestAckResponseMessage(coreCCRequest, receivedRequestMessage);
        exportRaoRequestAcknowledgment(responseMessage, coreCCRequest, destinationKey);
    }

    private ResponseMessage buildRaoRequestAckResponseMessage(InternalCoreCCRequest coreCCRequest,
                                                              RequestMessage receivedRequestMessage) {
        ResponseMessage responseMessage = new ResponseMessage();
        responseMessage.setHeader(new Header());
        responseMessage.getHeader().setVerb("reply");
        responseMessage.getHeader().setNoun(receivedRequestMessage.getHeader().getNoun());
        responseMessage.getHeader().setRevision(receivedRequestMessage.getHeader().getRevision());
        responseMessage.getHeader().setContext(receivedRequestMessage.getHeader().getContext());
        responseMessage.getHeader().setTimestamp(receivedRequestMessage.getHeader().getTimestamp());
        responseMessage.getHeader().setSource(NamingRules.XML_RESPONSE_GENERATOR_SENDER_ID);
        responseMessage.getHeader().setMessageID(String.format("%s-%s-F302-ACK", NamingRules.XML_RESPONSE_GENERATOR_SENDER_ID, DateTimeFormatter.ofPattern("yyyyMMdd").format(coreCCRequest.getTimestamp())));
        responseMessage.getHeader().setCorrelationID(receivedRequestMessage.getHeader().getCorrelationID());
        Reply reply = new Reply();
        reply.setResult("OK");
        responseMessage.setReply(reply);
        return responseMessage;
    }

    private void exportRaoRequestAcknowledgment(ResponseMessage responseMessage,
                                                InternalCoreCCRequest coreCCRequest,
                                                String destinationKey) {
        byte[] xml = marshallMessageAndSetJaxbProperties(responseMessage);

        String raoRequestAckFileName = NamingRules.generateRaoRequestAckFileName(coreCCRequest);
        String destinationPath = NamingRules.generateOutputsDestinationPath(destinationKey, raoRequestAckFileName);
        // Only upload ACK if no ACK has been uploaded
        if (minioAdapter.fileExists(destinationPath)) {
            LOGGER.info("ACK has already been uploaded !");
        } else {
            try (InputStream xmlIs = new ByteArrayInputStream(xml)) {
                LOGGER.info("Uploading ACK !");
                minioAdapter.uploadArtifact(destinationPath, xmlIs);
            } catch (IOException e) {
                throw new CoreCCInternalException(String.format("Exception occurred while uploading rao request ACK file of task %s", coreCCRequest.getId()), e);
            }
        }
    }

    private byte[] marshallMessageAndSetJaxbProperties(ResponseMessage responseMessage) {
        try {
            StringWriter stringWriter = new StringWriter();
            JAXBContext jaxbContext = JAXBContext.newInstance(ResponseMessage.class);
            Marshaller jaxbMarshaller = jaxbContext.createMarshaller();
            jaxbMarshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
            String eventMessage = "ResponseMessage";
            QName qName = new QName(XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI, eventMessage);
            JAXBElement<ResponseMessage> root = new JAXBElement<>(qName, ResponseMessage.class, responseMessage);
            jaxbMarshaller.marshal(root, stringWriter);
            return stringWriter.toString()
                    .replace("xsi:ResponseMessage", "ResponseMessage")
                    .getBytes();
        } catch (Exception e) {
            throw new CoreCCInternalException("Exception occurred during RAO Request ACK export.", e);
        }
    }

}
