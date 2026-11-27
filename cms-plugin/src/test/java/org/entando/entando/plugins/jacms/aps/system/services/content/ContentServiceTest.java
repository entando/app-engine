/*
 * Copyright 2015-Present Entando Inc. (http://www.entando.com) All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it under
 * the terms of the GNU Lesser General Public License as published by the Free
 * Software Foundation; either version 2.1 of the License, or (at your option)
 * any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more
 * details.
 */
package org.entando.entando.plugins.jacms.aps.system.services.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agiletec.aps.system.RequestContext;
import com.agiletec.aps.system.common.entity.model.EntitySearchFilter;
import com.agiletec.aps.system.common.model.dao.SearcherDaoPaginatedResult;
import com.agiletec.aps.system.common.entity.model.attribute.ListAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.MonoListAttribute;
import com.agiletec.aps.system.services.authorization.IAuthorizationManager;
import com.agiletec.aps.system.services.category.CategoryUtilizer;
import com.agiletec.aps.system.services.group.Group;
import com.agiletec.aps.system.services.group.GroupUtilizer;
import com.agiletec.aps.system.services.lang.ILangManager;
import com.agiletec.aps.system.services.lang.Lang;
import com.agiletec.aps.system.services.page.PageUtilizer;
import com.agiletec.aps.system.services.user.UserDetails;
import com.agiletec.plugins.jacms.aps.system.JacmsSystemConstants;
import com.agiletec.plugins.jacms.aps.system.services.content.ContentManager;
import com.agiletec.plugins.jacms.aps.system.services.content.ContentUtilizer;
import com.agiletec.plugins.jacms.aps.system.services.content.helper.IContentAuthorizationHelper;
import com.agiletec.plugins.jacms.aps.system.services.content.helper.PublicContentAuthorizationInfo;
import com.agiletec.plugins.jacms.aps.system.services.content.model.Content;
import com.agiletec.plugins.jacms.aps.system.services.content.model.ContentDto;
import com.agiletec.plugins.jacms.aps.system.services.content.model.ContentRecordVO;
import com.agiletec.plugins.jacms.aps.system.services.content.model.attribute.ImageAttribute;
import com.agiletec.plugins.jacms.aps.system.services.content.parse.attribute.ResourceAttributeHandler;
import com.agiletec.plugins.jacms.aps.system.services.contentmodel.ContentModel;
import com.agiletec.plugins.jacms.aps.system.services.contentmodel.ContentRestriction;
import com.agiletec.plugins.jacms.aps.system.services.contentmodel.IContentModelManager;
import com.agiletec.plugins.jacms.aps.system.services.dispenser.ContentRenderizationInfo;
import com.agiletec.plugins.jacms.aps.system.services.dispenser.IContentDispenser;
import com.agiletec.plugins.jacms.aps.system.services.resource.ResourceUtilizer;
import com.agiletec.plugins.jacms.aps.system.services.resource.model.AttachResource;
import com.agiletec.plugins.jacms.aps.system.services.resource.model.ImageResource;
import com.agiletec.plugins.jacms.aps.system.services.resource.model.ResourceInterface;
import com.agiletec.plugins.jacms.aps.system.services.searchengine.ICmsSearchEngineManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.entando.entando.aps.system.exception.ResourceNotFoundException;
import org.entando.entando.aps.system.exception.RestServerError;
import org.entando.entando.aps.system.services.component.IComponentDto;
import org.entando.entando.ent.exception.EntException;
import org.entando.entando.plugins.jacms.aps.system.services.resource.ResourcesService;
import org.entando.entando.plugins.jacms.web.content.ContentController;
import org.entando.entando.plugins.jacms.web.content.validator.RestContentListRequest;
import org.entando.entando.plugins.jacms.web.resource.model.FileAssetDto;
import org.entando.entando.plugins.jacms.web.resource.model.ImageAssetDto;
import org.entando.entando.web.common.exceptions.ResourcePermissionsException;
import org.entando.entando.web.common.exceptions.ValidationGenericException;
import org.entando.entando.web.common.model.Filter;
import org.entando.entando.web.common.model.PagedMetadata;
import org.entando.entando.web.common.model.RestListRequest;
import org.entando.entando.aps.system.services.component.ComponentUsageEntity;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalMatchers;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.lang.Nullable;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.ObjectError;

/**
 * @author E.Santoboni
 */
@ExtendWith(MockitoExtension.class)
class ContentServiceTest {

    public static final String FOUND_CONTENT_01 = "ART2";
    public static final String FOUND_CONTENT_02 = "ART5";
    public static final String FOUND_CONTENT_03 = "ART6";
    @Mock
    private ILangManager langManager;
    @Mock
    private ContentManager contentManager;
    @Mock
    private IContentModelManager contentModelManager;
    @Mock
    private IAuthorizationManager authorizationManager;
    @Mock
    private IContentAuthorizationHelper contentAuthorizationHelper;
    @Mock
    private IContentDispenser contentDispenser;
    @Mock
    private ContentTypeService contentTypeService;
    @Mock
    private ApplicationContext applicationContext;
    @Mock
    private ICmsSearchEngineManager searchEngineManager;
    @Mock
    private ResourcesService resourcesService;
    @InjectMocks
    private ContentService contentService;

    @BeforeEach
    void setUp() throws Exception {
        ContentServiceUtilizer serviceUtilizer = Mockito.mock(ContentServiceUtilizer.class);
        Map<String, ContentServiceUtilizer> map = new HashMap<>();
        map.put("service", serviceUtilizer);
        Mockito.lenient().when(this.applicationContext.getBeansOfType(ContentServiceUtilizer.class)).thenReturn(map);
    }

    @Test
    void getGroupUtilizer() throws Exception {
        List<String> contentsId = Arrays.asList("ART1", FOUND_CONTENT_01, "ART3"); // ART3 is unpublished
        when(((GroupUtilizer) this.contentManager).getGroupUtilizers(Mockito.anyString())).thenReturn(contentsId);
        when(this.contentManager.loadContent(AdditionalMatchers.or(Mockito.eq("ART1"), Mockito.eq(FOUND_CONTENT_01)),
                Mockito.eq(true))).thenReturn(Mockito.mock(Content.class));
        List<ContentDto> dtos = this.contentService.getGroupUtilizer("groupName");
        Assertions.assertEquals(2, dtos.size());
        Mockito.verify(((GroupUtilizer<String>) this.contentManager), Mockito.times(1)).getGroupUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(3)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getGroupUtilizerWithError() throws Exception {
        when(((GroupUtilizer) this.contentManager).getGroupUtilizers(Mockito.anyString())).thenThrow(EntException.class);
        Assertions.assertThrows(RestServerError.class, () -> {
            List<ContentDto> dtos = this.contentService.getGroupUtilizer("groupName");
        });
        Mockito.verify(((GroupUtilizer) this.contentManager), Mockito.times(1)).getGroupUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(0)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getCategoryUtilizer() throws Exception {
        List<String> contentsId = Arrays.asList("ART11", "ART22", "ART33");
        when(((CategoryUtilizer) this.contentManager).getCategoryUtilizers(Mockito.anyString())).thenReturn(contentsId);
        when(this.contentManager.loadContent(Mockito.anyString(), Mockito.eq(true))).thenReturn(Mockito.mock(Content.class));
        List<ContentDto> dtos = this.contentService.getCategoryUtilizer("categoryCode");
        Assertions.assertEquals(3, dtos.size());
        Mockito.verify(((CategoryUtilizer) this.contentManager), Mockito.times(1)).getCategoryUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(3)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getCategoryUtilizerWithError() throws Exception {
        when(((CategoryUtilizer) this.contentManager).getCategoryUtilizers(Mockito.anyString())).thenThrow(EntException.class);
        Assertions.assertThrows(RestServerError.class, () -> {
            List<ContentDto> dtos = this.contentService.getCategoryUtilizer("categoryCode");
        });
        Mockito.verify(((CategoryUtilizer) this.contentManager), Mockito.times(1)).getCategoryUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(0)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }
    
    @Test
    void getResourceUtilizer() throws Exception {
        List<String> contentsId = Arrays.asList("ART44", "ART55", "ART66");
        when(((ResourceUtilizer) this.contentManager).getResourceUtilizers(Mockito.anyString())).thenReturn(contentsId);
        when(this.contentManager.loadContent(Mockito.anyString(), Mockito.eq(true))).thenReturn(Mockito.mock(Content.class));
        List<ContentDto> dtos = this.contentService.getResourceUtilizer("resourceId");
        Assertions.assertEquals(3, dtos.size());
        Mockito.verify(((ResourceUtilizer) this.contentManager), Mockito.times(1)).getResourceUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(3)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getResourceUtilizerWithError() throws Exception {
        when(((ResourceUtilizer) this.contentManager).getResourceUtilizers(Mockito.anyString())).thenThrow(EntException.class);
        Assertions.assertThrows(RestServerError.class, () -> {
            List<ContentDto> dtos = this.contentService.getResourceUtilizer("resourceId");
        });
        Mockito.verify(((ResourceUtilizer) this.contentManager), Mockito.times(1)).getResourceUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(0)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }
    
    @Test
    void getPageUtilizer() throws Exception {
        List<String> contentsId = Arrays.asList("ART1111", "ART2222", "ART333", "ART444", FOUND_CONTENT_02);
        when(((PageUtilizer) this.contentManager).getPageUtilizers(Mockito.anyString())).thenReturn(contentsId);
        when(this.contentManager.loadContent(Mockito.anyString(), Mockito.eq(true))).thenReturn(Mockito.mock(Content.class));
        List<ContentDto> dtos = this.contentService.getPageUtilizer("pageCode");
        Assertions.assertEquals(5, dtos.size());
        Mockito.verify(((PageUtilizer) this.contentManager), Mockito.times(1)).getPageUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(5)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getPageUtilizerWithError() throws Exception {
        when(((PageUtilizer) this.contentManager).getPageUtilizers(Mockito.anyString())).thenThrow(EntException.class);
        Assertions.assertThrows(RestServerError.class, () -> {
            List<ContentDto> dtos = this.contentService.getPageUtilizer("pageCode");
        });
        Mockito.verify(((PageUtilizer) this.contentManager), Mockito.times(1)).getPageUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(0)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getContentUtilizer() throws Exception {
        List<String> contentsId = Arrays.asList("ART1111", "ART2222", "ART333", "ART444", FOUND_CONTENT_02, FOUND_CONTENT_03);
        when(((ContentUtilizer) this.contentManager).getContentUtilizers(Mockito.anyString())).thenReturn(contentsId);
        when(this.contentManager.loadContent(Mockito.anyString(), Mockito.eq(true))).thenReturn(Mockito.mock(Content.class));
        List<ContentDto> dtos = this.contentService.getContentUtilizer("NEW456");
        Assertions.assertEquals(6, dtos.size());
        Mockito.verify(((ContentUtilizer) this.contentManager), Mockito.times(1)).getContentUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(6)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getContentUtilizerWithError() throws Exception {
        when(((ContentUtilizer) this.contentManager).getContentUtilizers(Mockito.anyString())).thenThrow(EntException.class);
        Assertions.assertThrows(RestServerError.class, () -> {
            List<ContentDto> dtos = this.contentService.getContentUtilizer("NEW456");
        });
        Mockito.verify(((ContentUtilizer) this.contentManager), Mockito.times(1)).getContentUtilizers(Mockito.anyString());
        Mockito.verify(this.contentManager, Mockito.times(0)).loadContent(Mockito.anyString(), Mockito.eq(true));
    }

    @Test
    void getContentsWithHtml() throws Exception {
        RestContentListRequest requestList = this.createContentsRequest();
        requestList.setStatus(IContentService.STATUS_ONLINE);
        requestList.setPageSize(2);
        UserDetails user = Mockito.mock(UserDetails.class);
        when(this.langManager.getDefaultLang()).thenReturn(Mockito.mock(Lang.class));
        when(this.authorizationManager.getUserGroups(user)).thenReturn(new ArrayList<>());
        List<String> contentsId = Arrays.asList("ART1", FOUND_CONTENT_01);
        SearcherDaoPaginatedResult<String> paginatedResult = new SearcherDaoPaginatedResult<>();
        paginatedResult.setList(contentsId);
        paginatedResult.setCount(6);
        when((this.contentManager).getPaginatedPublicContentsId(Mockito.nullable(String[].class), Mockito.anyBoolean(),
                Mockito.nullable(EntitySearchFilter[].class), Mockito.any(List.class))).thenReturn(paginatedResult);
        when((this.contentDispenser).getRenderizationInfo(Mockito.nullable(String.class), Mockito.anyLong(),
                Mockito.nullable(String.class), Mockito.nullable(UserDetails.class), Mockito.anyBoolean())).thenReturn(Mockito.mock(ContentRenderizationInfo.class));
        this.createMockContent("ART");
        this.createMockContentModel("ART");
        PagedMetadata<ContentDto> metadata = this.contentService.getContents(requestList, user);
        Assertions.assertEquals(2, metadata.getBody().size());
        Mockito.verify(this.contentManager, Mockito.times(2)).loadContent(Mockito.anyString(), Mockito.eq(true));
        Mockito.verify(this.contentModelManager, Mockito.times(2)).getContentModel(10);
        Mockito.verify(this.contentDispenser, Mockito.times(2))
                .resolveLinks(Mockito.any(ContentRenderizationInfo.class), Mockito.nullable(RequestContext.class));
        Mockito.verifyZeroInteractions(this.searchEngineManager);
    }

    @Test
    void getContentsWithoutHtml() throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        RestContentListRequest requestList = prepareGetContentTest(user);
        this.createMockContent("ART");
        PagedMetadata<ContentDto> metadata = this.contentService.getContents(requestList, user);
        Assertions.assertEquals(3, metadata.getBody().size());
        Mockito.verify(this.contentManager, Mockito.times(3)).loadContent(Mockito.anyString(), Mockito.eq(true));
        Mockito.verifyZeroInteractions(this.contentDispenser);
        Mockito.verifyZeroInteractions(this.contentModelManager);
    }

    @Test
    void testGetContentsFullSearchText() throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        RestContentListRequest requestList = prepareGetContentTest(user);
        requestList.setForLinkingWithOwnerGroup("GROUP1");
        requestList.setPage(1);
        requestList.setPageSize(2);

        when(this.contentManager.loadContent(FOUND_CONTENT_01, true)).thenReturn(Mockito.mock(Content.class));
        when(this.contentManager.loadContent(FOUND_CONTENT_02, true)).thenReturn(Mockito.mock(Content.class));

        PagedMetadata<ContentDto> metadata = this.contentService.getContents(requestList, user);

        List<ContentDto> body = metadata.getBody();
        Assertions.assertEquals(2, body.size());
        Assertions.assertEquals(3, metadata.getTotalItems());
    }

    @Test
    void testGetContentsGenericUser() throws Exception {
        RestContentListRequest requestList = this.createContentsRequest();
        List<String> userGroups = List.of("GROUP1", "GROUP2");
        List<String> expectedGroups = List.of(Group.FREE_GROUP_NAME, "GROUP1", "GROUP2");
        this.testGetLinkableContentsViaOwnerGroup(requestList, userGroups, expectedGroups);
    }

    @Test
    void testGetLinkableContentsGenericUser() throws Exception {
        RestContentListRequest requestList = this.createContentsRequest();
        requestList.setForLinkingWithOwnerGroup("GROUP1");
        requestList.setForLinkingWithExtraGroups(List.of("GROUP2", "GROUP4"));

        List<String> userGroups = List.of("GROUP1", "GROUP2", "GROUP3");
        // Free group is always included by default
        // GROUP3 is excluded because has not been requested in linkability filter
        // GROUP4 is excluded because the user doesn't belong to it
        List<String> expectedGroups = List.of(Group.FREE_GROUP_NAME, "GROUP1", "GROUP2");

        this.testGetLinkableContentsViaOwnerGroup(requestList, userGroups, expectedGroups);
    }

    @Test
    void testContentsAnonymousUser() throws Exception {
        RestContentListRequest requestList = this.createContentsRequest();
        List<String> userGroups = List.of();
        List<String> expectedGroups = List.of(Group.FREE_GROUP_NAME);
        this.testGetLinkableContentsViaOwnerGroup(requestList, userGroups, expectedGroups);
    }

    @Test
    void testGetLinkableContentsAnonymousUser() throws Exception {

        RestContentListRequest requestList = this.createContentsRequest();
        requestList.setForLinkingWithOwnerGroup("GROUP1");
        requestList.setForLinkingWithExtraGroups(List.of("GROUP2"));

        List<String> userGroups = List.of();
        // linkability filters different from free group are ignored
        List<String> expectedGroups = List.of(Group.FREE_GROUP_NAME);

        this.testGetLinkableContentsViaOwnerGroup(requestList, userGroups, expectedGroups);
    }

    private void testGetLinkableContentsViaOwnerGroup(RestContentListRequest requestList, List<String> userGroups, List<String> expectedGroups) throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);

        requestList.setStatus(IContentService.STATUS_ONLINE);
        requestList.setMode(ContentService.MODE_LIST);

        List<Group> authorizedGroups = userGroups
                .stream().map(groupName -> {
                    Group group1 = new Group();
                    group1.setName(groupName);
                    return group1;
                }).collect(Collectors.toList());

        when(this.authorizationManager.getUserGroups(user)).thenReturn(authorizedGroups);
        List<String> contentsId = List.of(FOUND_CONTENT_01, FOUND_CONTENT_02);

        SearcherDaoPaginatedResult<String> paginatedResult = new SearcherDaoPaginatedResult<>();
        paginatedResult.setList(contentsId);
        paginatedResult.setCount(2);

        when((this.contentManager).getPaginatedPublicContentsId(Mockito.nullable(String[].class), Mockito.anyBoolean(),
                Mockito.nullable(EntitySearchFilter[].class), Mockito.anyCollection())).thenReturn(paginatedResult);

        this.addMockedLightweightContent(FOUND_CONTENT_01, "ART");
        this.addMockedLightweightContent(FOUND_CONTENT_02, "ART");

        PagedMetadata<ContentDto> metadata = this.contentService.getContents(requestList, user);

        List<ContentDto> body = metadata.getBody();
        Assertions.assertEquals(2, body.size());

        verify(this.contentManager).getPaginatedPublicContentsId(Mockito.nullable(String[].class), Mockito.anyBoolean(),
                Mockito.nullable(EntitySearchFilter[].class), Mockito.argThat(groups -> {
                    return groups.size() == expectedGroups.size() && groups.containsAll(expectedGroups);
                }));
    }

    @Test
    void getContentsWithModelError_1() throws Exception {
        RestContentListRequest requestList = this.createContentsRequest();
        requestList.setStatus(IContentService.STATUS_ONLINE);
        requestList.setModel("34");
        UserDetails user = Mockito.mock(UserDetails.class);
        Mockito.lenient().when(this.langManager.getDefaultLang()).thenReturn(Mockito.mock(Lang.class));
        when(this.authorizationManager.getUserGroups(user)).thenReturn(new ArrayList<>());
        List<String> contentsId = Arrays.asList("ART1", FOUND_CONTENT_01, "ART3", "ART4", FOUND_CONTENT_02, FOUND_CONTENT_03);
        SearcherDaoPaginatedResult<String> paginatedResult = new SearcherDaoPaginatedResult<>();
        paginatedResult.setList(contentsId);
        paginatedResult.setCount(6);
        when((this.contentManager).getPaginatedPublicContentsId(Mockito.nullable(String[].class), Mockito.anyBoolean(),
                Mockito.nullable(EntitySearchFilter[].class), Mockito.any(List.class))).thenReturn(paginatedResult);
        this.createMockContent("ART");
        this.createMockContentModel("ART");
        when(this.contentModelManager.getContentModel(34)).thenReturn(null);
        Assertions.assertThrows(ValidationGenericException.class, () -> {
            PagedMetadata<ContentDto> metadata = this.contentService.getContents(requestList, user);
        });
        Mockito.verify(this.contentManager, Mockito.times(1)).loadContent(Mockito.anyString(), Mockito.eq(true));
        Mockito.verify(this.contentModelManager, Mockito.times(1)).getContentModel(34);
        Mockito.verifyZeroInteractions(this.searchEngineManager);
        Mockito.verifyZeroInteractions(this.contentDispenser);
    }

    @Test
    void getContentsWithModelError_2() throws Exception {
        RestContentListRequest requestList = this.createContentsRequest();
        requestList.setStatus(IContentService.STATUS_ONLINE);
        requestList.setModel("list");
        UserDetails user = Mockito.mock(UserDetails.class);
        Mockito.lenient().when(this.langManager.getDefaultLang()).thenReturn(Mockito.mock(Lang.class));
        when(this.authorizationManager.getUserGroups(user)).thenReturn(new ArrayList<>());
        List<String> contentsId = Arrays.asList("ART1", FOUND_CONTENT_01, "ART3", "ART4", FOUND_CONTENT_02, FOUND_CONTENT_03);
        SearcherDaoPaginatedResult<String> paginatedResult = new SearcherDaoPaginatedResult<>();
        paginatedResult.setList(contentsId);
        paginatedResult.setCount(6);
        when((this.contentManager).getPaginatedPublicContentsId(Mockito.nullable(String[].class), Mockito.anyBoolean(),
                Mockito.nullable(EntitySearchFilter[].class), Mockito.any(List.class))).thenReturn(paginatedResult);
        this.createMockContent("ART");
        this.createMockContentModel("NEW");
        Assertions.assertThrows(ValidationGenericException.class, () -> {
            PagedMetadata<ContentDto> metadata = this.contentService.getContents(requestList, user);
        });
        Mockito.verify(this.contentManager, Mockito.times(1)).loadContent(Mockito.anyString(), Mockito.eq(true));
        Mockito.verify(this.contentModelManager, Mockito.times(1)).getContentModel(10);
        Mockito.verifyZeroInteractions(this.searchEngineManager);
        Mockito.verifyZeroInteractions(this.contentDispenser);
    }

    protected RestContentListRequest createContentsRequest() {
        RestContentListRequest requestList = new RestContentListRequest();
        Filter[] filters = new Filter[]{new Filter("attribute", "test", "eq")};
        requestList.setFilters(filters);
        requestList.setModel("list");
        requestList.setResolveLink(true);
        requestList.setStatus(IContentService.STATUS_DRAFT);
        return requestList;
    }

    protected void createMockContent(String typeCode) throws Exception {
        addMockedContent(null, typeCode, null, null);
    }

    protected void addMockedContent(String id, String typeCode,
            @Nullable String ownerGroup, @Nullable String extraGroup) throws Exception {
        Content mockContent = Mockito.mock(Content.class);
        Mockito.when(mockContent.getListModel()).thenReturn("10");
        Mockito.when(mockContent.getDefaultModel()).thenReturn("20");
        Mockito.when(mockContent.getTypeCode()).thenReturn(typeCode);
        if (ownerGroup != null) {
            Mockito.when(mockContent.getMainGroup()).thenReturn(ownerGroup);
        }
        if (extraGroup != null) {
            Mockito.when(mockContent.getGroups()).thenReturn(new HashSet<>(Arrays.asList(extraGroup.split(","))));
        }
        if (id == null) {
            Mockito.when(this.contentManager.loadContent(Mockito.anyString(), Mockito.anyBoolean())).thenReturn(mockContent);
        } else {
            Mockito.when(this.contentManager.loadContent(Mockito.eq(id), Mockito.anyBoolean())).thenReturn(mockContent);
        }
    }

    private void addMockedLightweightContent(String id, String typeCode) throws Exception {
        ContentRecordVO contentRecord = new ContentRecordVO();
        contentRecord.setTypeCode(typeCode);
        contentRecord.setVersion("1.5");
        when(this.contentManager.loadContentVO(id)).thenReturn(contentRecord);
    }

    protected void createMockContentModel(String typeCode) throws Exception {
        ContentModel mockContentModel = Mockito.mock(ContentModel.class);
        Mockito.lenient().when(mockContentModel.getContentType()).thenReturn(typeCode);
        Mockito.lenient().when(mockContentModel.getContentShape()).thenReturn("Content model");
        when(this.contentModelManager.getContentModel(Mockito.anyLong())).thenReturn(mockContentModel);
    }

    @Test
    void getContent() throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        when(this.langManager.getDefaultLang()).thenReturn(Mockito.mock(Lang.class));
        when(this.authorizationManager.getUserGroups(user)).thenReturn(new ArrayList<>());
        PublicContentAuthorizationInfo pcai = Mockito.mock(PublicContentAuthorizationInfo.class);
        when(pcai.isUserAllowed(ArgumentMatchers.<String>anyList())).thenReturn(true);
        when(this.contentAuthorizationHelper.getAuthorizationInfo(Mockito.anyString())).thenReturn(pcai);
        Mockito.lenient().when((this.contentDispenser).getRenderizationInfo(Mockito.nullable(String.class), Mockito.anyLong(),
                Mockito.nullable(String.class), Mockito.nullable(RequestContext.class), Mockito.anyBoolean())).thenReturn(Mockito.mock(ContentRenderizationInfo.class));
        this.createMockContent("ART");
        this.createMockContentModel("ART");
        ContentDto dto = this.contentService.getContent("ART11", "list", IContentService.STATUS_ONLINE, null, false, user);
        Assertions.assertNotNull(dto);
        Mockito.verify(this.contentManager, Mockito.times(1)).loadContent(Mockito.anyString(), Mockito.eq(true));
        Mockito.verify(this.contentModelManager, Mockito.times(1)).getContentModel(10);
        Mockito.verify(this.contentDispenser, Mockito.times(0))
                .resolveLinks(Mockito.any(ContentRenderizationInfo.class), Mockito.nullable(RequestContext.class));
        Mockito.verifyZeroInteractions(this.searchEngineManager);
    }

    @Test
    void getContentWithError_1() throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        Mockito.lenient().when(this.langManager.getDefaultLang()).thenReturn(Mockito.mock(Lang.class));
        when(this.authorizationManager.getUserGroups(user)).thenReturn(new ArrayList<>());
        PublicContentAuthorizationInfo pcai = Mockito.mock(PublicContentAuthorizationInfo.class);
        when(pcai.isUserAllowed(ArgumentMatchers.<String>anyList())).thenReturn(true);
        when(this.contentAuthorizationHelper.getAuthorizationInfo(Mockito.anyString())).thenReturn(pcai);
        when(this.contentManager.loadContent(Mockito.anyString(), Mockito.eq(true))).thenReturn(null);
        Assertions.assertThrows(ResourceNotFoundException.class, () -> {
            ContentDto dto = this.contentService.getContent("ART11", "list", IContentService.STATUS_ONLINE, null, false, user);
        });
        Mockito.verify(this.contentManager, Mockito.times(1)).loadContent(Mockito.anyString(), Mockito.eq(true));
        Mockito.verifyZeroInteractions(this.contentModelManager);
        Mockito.verifyZeroInteractions(this.contentDispenser);
        Mockito.verifyZeroInteractions(this.searchEngineManager);
    }

    @Test
    void getContentWithError_2() throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        when(this.contentAuthorizationHelper.getAuthorizationInfo(Mockito.anyString())).thenReturn(null);
        Assertions.assertThrows(ResourceNotFoundException.class, () -> {
            ContentDto dto = this.contentService.getContent("ART11", "list", IContentService.STATUS_ONLINE, null, false, user);
        });
        Mockito.verifyZeroInteractions(this.contentModelManager);
        Mockito.verifyZeroInteractions(this.contentDispenser);
        Mockito.verifyZeroInteractions(this.contentManager);
        Mockito.verifyZeroInteractions(this.searchEngineManager);
        Mockito.verifyZeroInteractions(this.langManager);
    }

    private RestContentListRequest prepareGetContentTest(UserDetails user) throws EntException {
        RestContentListRequest requestList = this.createContentsRequest();
        requestList.setStatus(IContentService.STATUS_ONLINE);
        requestList.setModel(null);
        requestList.setPage(1);
        requestList.setPageSize(5);
        requestList.setText("text");
        when(this.langManager.getDefaultLang()).thenReturn(Mockito.mock(Lang.class));
        when(this.authorizationManager.getUserGroups(user)).thenReturn(new ArrayList<>());
        List<String> contentsId = new ArrayList<>(
                Arrays.asList("ART1", FOUND_CONTENT_01, "ART3", "ART4", FOUND_CONTENT_02, FOUND_CONTENT_03));
        when((this.contentManager).loadPublicContentsId(Mockito.nullable(String[].class), Mockito.anyBoolean(),
                Mockito.nullable(EntitySearchFilter[].class), Mockito.any(List.class))).thenReturn(contentsId);
        when(this.searchEngineManager.searchEntityId(Mockito.nullable(String.class),
                Mockito.eq("text"), Mockito.any())).thenReturn(
                Arrays.asList("ART7", FOUND_CONTENT_03, "ART8", "ART12", FOUND_CONTENT_01, FOUND_CONTENT_02));
        return requestList;
    }
    
    @Test
    void shouldFindReferences() throws Exception {
        ContentServiceUtilizer utilizer = Mockito.mock(ContentServiceUtilizer.class);
        List<IComponentDto> components = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            IComponentDto dto = Mockito.mock(IComponentDto.class);
            components.add(dto);
        }
        when(utilizer.getManagerName()).thenReturn("service");
        when(utilizer.getContentUtilizer(Mockito.anyString())).thenReturn(components);
        when(this.applicationContext.getBeansOfType(ContentServiceUtilizer.class)).thenReturn(Map.of("service", utilizer));
        when(this.contentManager.loadContent("ART123", false)).thenReturn(Mockito.mock(Content.class));
        PagedMetadata<?> result = contentService.getContentReferences("ART123", 
                "service", Mockito.mock(UserDetails.class), new RestListRequest());
        Assertions.assertEquals(5, result.getBody().size());
    }
    
    @Test
    void shouldFindComponentDto() throws Exception {
        this.addMockedContent("ART123", "ART", null, null);
        Optional<IComponentDto> dto = this.contentService.getComponentDto("ART123");
        assertThat(dto).isNotEmpty();
        Assertions.assertTrue(dto.get() instanceof ContentDto);
    }
    
    @Test
    void shouldFindUtilizers() {
        ContentServiceUtilizer utilizer = Mockito.mock(ContentServiceUtilizer.class);
        List<IComponentDto> components = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            IComponentDto dto = Mockito.mock(IComponentDto.class);
            components.add(dto);
        }
        when(utilizer.getContentUtilizer(Mockito.anyString())).thenReturn(components);
        when(this.applicationContext.getBeansOfType(ContentServiceUtilizer.class)).thenReturn(Map.of("service", utilizer));
        PagedMetadata<ComponentUsageEntity> result = contentService.getComponentUsageDetails("test", new RestListRequest());
        Assertions.assertEquals(3, result.getBody().size());
        
        int usage = contentService.getComponentUsage("test");
        Assertions.assertEquals(result.getBody().size(), usage);
    }
    
    @Test
    void shouldForceDeleteComponent() throws Exception {
        when(this.contentManager.loadContent("ART123", false)).thenReturn(Mockito.mock(Content.class));
        when(this.contentManager.loadContent("ART123", true)).thenReturn(Mockito.mock(Content.class)).thenReturn(null);
        this.contentService.deleteComponent("ART123");
        Mockito.verify(contentManager, Mockito.times(1)).removeOnLineContent(Mockito.any(Content.class));
        Mockito.verifyNoInteractions(contentAuthorizationHelper);
        Mockito.verify(contentManager, Mockito.times(1)).deleteContent(Mockito.any(Content.class));
    }
    
    @Test
    void shouldDeleteContent() throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        when(this.contentManager.loadContent("ART456", false)).thenReturn(Mockito.mock(Content.class));
        when(this.contentAuthorizationHelper.isAuthToEdit(Mockito.eq(user), Mockito.any(Content.class))).thenReturn(true);
        this.contentService.deleteContent("ART456", user);
        Mockito.verify(contentManager, Mockito.times(0)).removeOnLineContent(Mockito.any(Content.class));
        Mockito.verify(contentManager, Mockito.times(1)).deleteContent(Mockito.any(Content.class));
    }

    @Test
    void updateContentShouldRejectOwnerGroupTheUserIsNotAuthorizedOn() throws Exception {
        UserDetails user = this.mockEditorOnStoredContent("ART7", "coach");
        when(this.authorizationManager.isAuthOnGroup(user, "customers")).thenReturn(false);
        ContentDto request = this.createUpdateRequest("ART7", "customers");
        BindingResult bindingResult = new BeanPropertyBindingResult(request, "content");

        ResourcePermissionsException ex = Assertions.assertThrows(ResourcePermissionsException.class,
                () -> this.contentService.updateContent(request, user, bindingResult));

        ObjectError error = ex.getBindingResult().getAllErrors().get(0);
        Assertions.assertEquals(ContentController.ERRCODE_UNAUTHORIZED_CONTENT, error.getCode());
        Assertions.assertArrayEquals(new Object[]{"customers"}, error.getArguments());
        Mockito.verify(this.contentManager, Mockito.never()).saveContent(Mockito.any());
    }

    @Test
    void updateContentShouldSaveOwnerGroupTheUserIsAuthorizedOn() throws Exception {
        UserDetails user = this.mockEditorOnStoredContent("ART7", "coach");
        when(this.authorizationManager.isAuthOnGroup(user, "customers")).thenReturn(true);
        ContentDto request = this.createUpdateRequest("ART7", "customers");

        this.contentService.updateContent(request, user, new BeanPropertyBindingResult(request, "content"));

        Content saved = this.captureSavedContent();
        Assertions.assertEquals("customers", saved.getMainGroup());
        Assertions.assertEquals(ContentRestriction.RESTRICTED_VALUE, saved.getRestriction());
    }

    @Test
    void updateContentShouldNotCheckUnchangedOwnerGroup() throws Exception {
        UserDetails user = this.mockEditorOnStoredContent("ART7", "coach");
        ContentDto request = this.createUpdateRequest("ART7", "coach");

        this.contentService.updateContent(request, user, new BeanPropertyBindingResult(request, "content"));

        Assertions.assertEquals("coach", this.captureSavedContent().getMainGroup());
        Mockito.verify(this.authorizationManager, Mockito.never()).isAuthOnGroup(Mockito.any(), Mockito.anyString());
    }

    @Test
    void updateContentWithoutOwnerGroupShouldKeepStoredGroupAndRestriction() throws Exception {
        UserDetails user = this.mockEditorOnStoredContent("ART7", Group.FREE_GROUP_NAME);
        ContentDto request = this.createUpdateRequest("ART7", null);

        this.contentService.updateContent(request, user, new BeanPropertyBindingResult(request, "content"));

        Content saved = this.captureSavedContent();
        Assertions.assertEquals(Group.FREE_GROUP_NAME, saved.getMainGroup());
        Assertions.assertEquals(ContentRestriction.OPEN_VALUE, saved.getRestriction());
        Mockito.verify(this.authorizationManager, Mockito.never()).isAuthOnGroup(Mockito.any(), Mockito.anyString());
    }

    @Test
    void updateContentShouldRequireEditAuthorizationOnOwnerGroup() throws Exception {
        UserDetails user = this.mockReadOnlyUserOnStoredContent("ART7");
        ContentDto request = this.createUpdateRequest("ART7", null);
        BindingResult bindingResult = new BeanPropertyBindingResult(request, "content");

        Assertions.assertThrows(ResourcePermissionsException.class,
                () -> this.contentService.updateContent(request, user, bindingResult));

        Mockito.verify(this.contentManager, Mockito.never()).saveContent(Mockito.any());
    }

    @Test
    void deleteContentShouldRequireEditAuthorizationOnOwnerGroup() throws Exception {
        UserDetails user = this.mockReadOnlyUserOnStoredContent("ART7");

        Assertions.assertThrows(ResourcePermissionsException.class, () -> this.contentService.deleteContent("ART7", user));

        Mockito.verify(this.contentManager, Mockito.never()).deleteContent(Mockito.any(Content.class));
    }

    @Test
    void unpublishContentShouldRequireEditAuthorizationOnOwnerGroup() throws Exception {
        UserDetails user = this.mockReadOnlyUserOnStoredContent("ART7");
        when(this.contentManager.loadContent("ART7", true)).thenReturn(Mockito.mock(Content.class));

        Assertions.assertThrows(ResourcePermissionsException.class,
                () -> this.contentService.updateContentStatus("ART7", "draft", user));

        Mockito.verify(this.contentManager, Mockito.never()).removeOnLineContent(Mockito.any());
    }

    @Test
    void publishContentShouldRequireEditAuthorizationOnOwnerGroup() throws Exception {
        UserDetails user = this.mockReadOnlyUserOnStoredContent("ART7");

        Assertions.assertThrows(ResourcePermissionsException.class,
                () -> this.contentService.updateContentStatus("ART7", "published", user));

        Mockito.verify(this.contentManager, Mockito.never()).insertOnLineContent(Mockito.any());
    }

    private UserDetails mockEditorOnStoredContent(String id, String mainGroup) throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        Mockito.lenient().when(user.getUsername()).thenReturn("editor");
        Content stored = this.createStoredContent(id, mainGroup);
        Mockito.lenient().when(this.contentManager.loadContent(id, false)).thenReturn(stored);
        Mockito.lenient().when(this.contentManager.getEntity(id)).thenReturn(this.createStoredContent(id, mainGroup));
        Content prototype = this.createStoredContent(null, null);
        Mockito.lenient().when(this.contentManager.getEntityPrototype("BNR")).thenReturn(prototype);
        Mockito.lenient().when(this.contentManager.getName()).thenReturn(JacmsSystemConstants.CONTENT_MANAGER);
        this.contentService.setEntityManagers(List.of(this.contentManager));
        Mockito.lenient().when(this.contentAuthorizationHelper.isAuthToEdit(user, stored)).thenReturn(true);
        Mockito.lenient().when(this.contentAuthorizationHelper.isAuthToEdit(Mockito.eq(user), Mockito.anyString(), Mockito.anyBoolean()))
                .thenReturn(true);
        return user;
    }

    private UserDetails mockReadOnlyUserOnStoredContent(String id) throws Exception {
        UserDetails user = Mockito.mock(UserDetails.class);
        Content stored = this.createStoredContent(id, "customers");
        when(this.contentManager.loadContent(id, false)).thenReturn(stored);
        when(this.contentAuthorizationHelper.isAuthToEdit(user, stored)).thenReturn(false);
        Mockito.lenient().when(this.contentAuthorizationHelper.isAuthToEdit(Mockito.eq(user), Mockito.anyString(), Mockito.anyBoolean()))
                .thenReturn(true);
        return user;
    }

    private Content createStoredContent(String id, String mainGroup) {
        Content content = new Content();
        content.setId(id);
        content.setTypeCode("BNR");
        content.setMainGroup(mainGroup);
        return content;
    }

    private ContentDto createUpdateRequest(String id, String mainGroup) {
        ContentDto request = new ContentDto();
        request.setId(id);
        request.setTypeCode("BNR");
        request.setDescription("Updated");
        request.setMainGroup(mainGroup);
        return request;
    }

    private Content captureSavedContent() throws Exception {
        ArgumentCaptor<Content> captor = ArgumentCaptor.forClass(Content.class);
        Mockito.verify(this.contentManager).saveContent(captor.capture());
        return captor.getValue();
    }


    @Test
    void getDtoBuilderShouldReturnResourceMetadataOfTheLanguage() {
        ImageResource resource = Mockito.mock(ImageResource.class);
        ImageAttribute imageAttribute = this.createImageAttribute();
        imageAttribute.setResource(resource, "en");
        imageAttribute.setText("Image EN", "en");
        imageAttribute.setMetadata("alt", "en", "Alt EN");
        imageAttribute.setMetadata("title", "en", "Title EN");
        Content content = this.createContentWithAttribute(imageAttribute);
        when(this.resourcesService.convertResourceToDto(resource))
                .thenReturn(ImageAssetDto.builder().id("44").build());

        ContentDto dto = this.contentService.getDtoBuilder().convert(content);

        ImageAssetDto value = (ImageAssetDto) dto.getAttributes().get(0).getValues().get("en");
        Assertions.assertEquals(Map.of("alt", "Alt EN", "title", "Title EN"), value.getMetadata());
        Assertions.assertEquals("Image EN", value.getName());
    }

    @Test
    void scanResourceElementShouldRejectResourceOfAnotherType() {
        ResourceInterface resource = new AttachResource();
        resource.setId("7");
        ImageAttribute imageAttribute = this.createImageAttribute();
        imageAttribute.setResource(resource, "en");
        imageAttribute.setText("Document", "en");
        Content content = this.createContentWithAttribute(imageAttribute);
        when(this.resourcesService.getAsset("7", null))
                .thenReturn(FileAssetDto.builder().id("7").group(Group.FREE_GROUP_NAME).build());
        Mockito.lenient().when(this.resourcesService.convertResourceType(FileAssetDto.RESOURCE_TYPE)).thenReturn("Attach");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanResourceElement(content, bindingResult, imageAttribute);

        Assertions.assertTrue(bindingResult.hasErrors());
    }

    @Test
    void scanResourceElementShouldAcceptResourceOfTheAttributeType() {
        ResourceInterface resource = new AttachResource();
        resource.setId("44");
        ImageAttribute imageAttribute = this.createImageAttribute();
        imageAttribute.setResource(resource, "en");
        imageAttribute.setText("Image", "en");
        Content content = this.createContentWithAttribute(imageAttribute);
        when(this.resourcesService.getAsset("44", null))
                .thenReturn(ImageAssetDto.builder().id("44").group(Group.FREE_GROUP_NAME).build());
        Mockito.lenient().when(this.resourcesService.convertResourceType(ImageAssetDto.RESOURCE_TYPE)).thenReturn("Image");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanResourceElement(content, bindingResult, imageAttribute);

        Assertions.assertFalse(bindingResult.hasErrors());
    }

    @Test
    void scanResourceElementShouldRejectResourceMissingInDefaultLanguage() {
        ResourceInterface resource = new AttachResource();
        resource.setId("44");
        ImageAttribute imageAttribute = this.createImageAttribute();
        imageAttribute.setResource(resource, "it");
        imageAttribute.setText("Image IT", "it");
        Content content = this.createContentWithAttribute(imageAttribute);
        when(this.resourcesService.getAsset("44", null))
                .thenReturn(ImageAssetDto.builder().id("44").group(Group.FREE_GROUP_NAME).build());
        Mockito.lenient().when(this.resourcesService.convertResourceType(ImageAssetDto.RESOURCE_TYPE)).thenReturn("Image");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanResourceElement(content, bindingResult, imageAttribute);

        Assertions.assertTrue(bindingResult.hasErrors());
    }

    @Test
    void scanResourceElementShouldUseResourceDescriptionWhenTextIsMissing() {
        ImageAttribute imageAttribute = this.createImageAttribute();
        ResourceInterface resourceEn = new AttachResource();
        resourceEn.setId("44");
        imageAttribute.setResource(resourceEn, "en");
        ResourceInterface resourceIt = new AttachResource();
        resourceIt.setId("44");
        imageAttribute.setResource(resourceIt, "it");
        imageAttribute.setText("Image IT", "it");
        Content content = this.createContentWithAttribute(imageAttribute);
        when(this.resourcesService.getAsset("44", null))
                .thenReturn(ImageAssetDto.builder().id("44").description("Photo description").group(Group.FREE_GROUP_NAME).build());
        Mockito.lenient().when(this.resourcesService.convertResourceType(ImageAssetDto.RESOURCE_TYPE)).thenReturn("Image");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanResourceElement(content, bindingResult, imageAttribute);

        Assertions.assertFalse(bindingResult.hasErrors());
        Assertions.assertEquals("Photo description", imageAttribute.getTextForLang("en"));
        Assertions.assertEquals("Image IT", imageAttribute.getTextForLang("it"));
    }

    @Test
    void scanResourceElementShouldUseResourceDescriptionInNonDefaultLanguage() {
        ImageAttribute imageAttribute = this.createImageAttribute();
        imageAttribute.setResource(this.createPlaceholder("44"), "en");
        imageAttribute.setText("Image EN", "en");
        imageAttribute.setResource(this.createPlaceholder("44"), "it");
        Content content = this.createContentWithAttribute(imageAttribute);
        this.mockImageAsset("44", "Photo description");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanResourceElement(content, bindingResult, imageAttribute);

        Assertions.assertFalse(bindingResult.hasErrors());
        Assertions.assertEquals("Image EN", imageAttribute.getTextForLang("en"));
        Assertions.assertEquals("Photo description", imageAttribute.getTextForLang("it"));
    }

    @Test
    void scanResourceElementShouldAcceptResourceInDefaultAndOtherLanguage() {
        ImageAttribute imageAttribute = this.createImageAttribute();
        imageAttribute.setResource(this.createPlaceholder("44"), "en");
        imageAttribute.setText("Image EN", "en");
        imageAttribute.setResource(this.createPlaceholder("44"), "it");
        imageAttribute.setText("Image IT", "it");
        Content content = this.createContentWithAttribute(imageAttribute);
        this.mockImageAsset("44", "Photo description");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanResourceElement(content, bindingResult, imageAttribute);

        Assertions.assertFalse(bindingResult.hasErrors());
    }

    @Test
    void scanEntityShouldFillMissingTextBeforeValidatingAttributes() {
        ImageAttribute imageAttribute = this.createImageAttribute();
        imageAttribute.setResource(this.createPlaceholder("44"), "en");
        Content content = this.createContentWithAttribute(imageAttribute);
        this.mockImageAsset("44", "Photo description");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanEntity(content, bindingResult);

        Assertions.assertFalse(bindingResult.hasErrors());
        Assertions.assertEquals("Photo description", imageAttribute.getTextForLang("en"));
    }

    @Test
    void scanEntityShouldAcceptListElementResourceInDefaultLanguage() {
        ListAttribute list = this.createImageList();
        ImageAttribute element = (ImageAttribute) list.addAttribute("it");
        element.setResource(this.createPlaceholder("44"), "en");
        element.setText("Image in the IT list", "en");
        Content content = this.createContentWithList(list);
        this.mockImageAsset("44", "Photo description");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanEntity(content, bindingResult);

        Assertions.assertEquals("en", element.getDefaultLangCode());
        Assertions.assertFalse(bindingResult.hasErrors(), bindingResult.toString());
    }

    @Test
    void scanEntityShouldRejectListElementResourceOnlyInItsListLanguage() {
        ListAttribute list = this.createImageList();
        ImageAttribute element = (ImageAttribute) list.addAttribute("it");
        element.setResource(this.createPlaceholder("44"), "it");
        element.setText("Image IT", "it");
        Content content = this.createContentWithList(list);
        this.mockImageAsset("44", "Photo description");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanEntity(content, bindingResult);

        Assertions.assertEquals(1, bindingResult.getErrorCount(), bindingResult.toString());
        Assertions.assertEquals("List attribute 'image' - Lang 'Italiano' - Index '1' Invalid: null",
                bindingResult.getAllErrors().get(0).getDefaultMessage());
    }

    @Test
    void scanResourceElementShouldRejectMonolistElementResourceMissingInDefaultLanguage() {
        ImageAttribute nestedType = this.createImageAttribute();
        nestedType.setHandler(new ResourceAttributeHandler());
        MonoListAttribute gallery = new MonoListAttribute();
        gallery.setName("gallery");
        gallery.setType("Monolist");
        gallery.setDefaultLangCode("en");
        gallery.setNestedAttributeType(nestedType);
        ImageAttribute element = (ImageAttribute) gallery.addAttribute();
        element.setResource(this.createPlaceholder("44"), "it");
        element.setText("Image IT", "it");
        Content content = new Content();
        content.setTypeCode("BNR");
        content.setMainGroup(Group.FREE_GROUP_NAME);
        content.addAttribute(gallery);
        this.mockImageAsset("44", "Photo description");
        BindingResult bindingResult = new BeanPropertyBindingResult(content, "content");

        this.contentService.scanResourceElement(content, bindingResult, gallery);

        Assertions.assertTrue(bindingResult.hasErrors());
    }

    private ResourceInterface createPlaceholder(String id) {
        ResourceInterface resource = new AttachResource();
        resource.setId(id);
        return resource;
    }

    private void mockImageAsset(String id, String description) {
        Mockito.lenient().when(this.resourcesService.getAsset(id, null))
                .thenReturn(ImageAssetDto.builder().id(id).description(description).group(Group.FREE_GROUP_NAME).build());
        Mockito.lenient().when(this.resourcesService.convertResourceType(ImageAssetDto.RESOURCE_TYPE)).thenReturn("Image");
    }

    private ImageAttribute createImageAttribute() {
        ImageAttribute imageAttribute = new ImageAttribute();
        imageAttribute.setName("image");
        imageAttribute.setType("Image");
        imageAttribute.setDefaultLangCode("en");
        return imageAttribute;
    }

    private ListAttribute createImageList() {
        ImageAttribute nestedType = this.createImageAttribute();
        nestedType.setHandler(new ResourceAttributeHandler());
        ListAttribute list = new ListAttribute();
        list.setName("images");
        list.setType("List");
        list.setDefaultLangCode("en");
        list.setNestedAttributeType(nestedType);
        return list;
    }

    private Content createContentWithList(ListAttribute list) {
        Lang en = new Lang();
        en.setCode("en");
        en.setDescr("English");
        en.setDefault(true);
        Lang it = new Lang();
        it.setCode("it");
        it.setDescr("Italiano");
        Mockito.lenient().when(this.langManager.getLangs()).thenReturn(List.of(en, it));
        Mockito.lenient().when(this.langManager.getDefaultLang()).thenReturn(en);
        list.setLangManager(this.langManager);
        Content content = new Content();
        content.setTypeCode("BNR");
        content.setMainGroup(Group.FREE_GROUP_NAME);
        content.addAttribute(list);
        return content;
    }

    private Content createContentWithAttribute(ImageAttribute attribute) {
        Content content = new Content();
        content.setId("BNR1");
        content.setTypeCode("BNR");
        content.setMainGroup(Group.FREE_GROUP_NAME);
        content.addAttribute(attribute);
        return content;
    }

}
