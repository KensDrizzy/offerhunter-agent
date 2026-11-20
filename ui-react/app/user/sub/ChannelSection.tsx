import { QueryFeedback } from "@/components/ui/query-feedback";
import { useState, useEffect } from "react";
import { ExternalLink } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useToast } from "@/hooks/use-toast";
import {
  ChannelConfig,
  fetchDingTalkBindingInfo,
  fetchDingTalkBind,
  fetchFeiShuBindingInfo,
  fetchFeiShuBind,
  fetchWeChatBindQrCode,
  fetchWeChatBindingInfo,
  WeChatAccount,
  getUserDetail,
  updateUserDetail,
} from "@/lib/api";

interface UserInfo {
  id?: number;
  nickname?: string;
  avatar?: string;
  dingDingId?: string;
  feiShuId?: string;
  wxId?: string;
}

export default function ChannelSection() {
  const { toast } = useToast();
  const [activeTab, setActiveTab] = useState("dingtalk");
  const [dingtalkList, setDingtalkList] = useState<ChannelConfig[]>([]);
  const [feishuList, setFeishuList] = useState<ChannelConfig[]>([]);
  const [wechatList, setWechatList] = useState<WeChatAccount[]>([]);
  const [wechatEnabled, setWechatEnabled] = useState<boolean>(false);
  const [wechatLoading, setWechatLoading] = useState<boolean>(true);
  const [wechatError, setWechatError] = useState<string | null>(null);
  const [dingStatus, setDingStatus] = useState({ loading: true, enabled: false, error: "" });
  const [feiStatus, setFeiStatus] = useState({ loading: true, enabled: false, error: "" });
  const [userStatus, setUserStatus] = useState({ loading: true, error: "" });
  const [userInfo, setUserInfo] = useState<UserInfo>({});
  const [dingtalkForm, setDingtalkForm] = useState<ChannelConfig>({
    appId: "",
    appSecret: "",
    mode: "WEBHOOK",
    scope: "OWNER",
    botName: "",
    aiCardId: "",
  });
  const [feishuForm, setFeishuForm] = useState<ChannelConfig>({
    appId: "",
    appSecret: "",
    mode: "WEBHOOK",
    scope: "OWNER",
    botName: "",
  });
  const [editingDingtalkBot, setEditingDingtalkBot] = useState<ChannelConfig | null>(null);
  const [editingFeishuBot, setEditingFeishuBot] = useState<ChannelConfig | null>(null);
  const [dingtalkOpenIdForm, setDingtalkOpenIdForm] = useState({
    openId: "",
  });
  const [feishuOpenIdForm, setFeishuOpenIdForm] = useState({
    openId: "",
  });
  const [dingtalkDialogOpen, setDingtalkDialogOpen] = useState(false);
  const [feishuDialogOpen, setFeishuDialogOpen] = useState(false);
  const [dingtalkUserBindDialogOpen, setDingtalkUserBindDialogOpen] = useState(false);
  const [feishuUserBindDialogOpen, setFeishuUserBindDialogOpen] = useState(false);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    loadChannelData();
    loadWechatData();
  }, []);

  // AIDEV-NOTE: AI-GENERATED 微信查询独立反馈，失败不清空其他渠道数据。
  const loadWechatData = async () => {
    setWechatLoading(true);
    setWechatError(null);
    try {
      const data = await fetchWeChatBindingInfo();
      setWechatList(data.accounts);
      setWechatEnabled(data.enabled);
    } catch (error: unknown) {
      setWechatEnabled(false);
      setWechatError(error instanceof Error ? error.message : "加载微信账号失败");
    } finally {
      setWechatLoading(false);
    }
  };

  // AIDEV-NOTE: AI-GENERATED 渠道独立加载，禁用与错误均不可提交绑定。
  const loadBot = async (kind: "ding" | "fei") => {
    const setStatus = kind === "ding" ? setDingStatus : setFeiStatus;
    setStatus({ loading: true, enabled: false, error: "" });
    try {
      const data = await (kind === "ding" ? fetchDingTalkBindingInfo() : fetchFeiShuBindingInfo());
      (kind === "ding" ? setDingtalkList : setFeishuList)(data.accounts);
      setStatus({ loading: false, enabled: data.enabled, error: "" });
    } catch (error: unknown) {
      setStatus({ loading: false, enabled: false, error: error instanceof Error ? error.message : "加载渠道失败" });
    }
  };
  const loadUser = async () => {
    setUserStatus({ loading: true, error: "" });
    try { setUserInfo(await getUserDetail()); setUserStatus({ loading: false, error: "" }); }
    catch (error: unknown) { setUserStatus({ loading: false, error: error instanceof Error ? error.message : "加载账号失败" }); }
  };
  const loadChannelData = () => { void loadBot("ding"); void loadBot("fei"); void loadUser(); };

  const handleDingtalkBind = async () => {
    if (!dingtalkForm.appId || !dingtalkForm.appSecret) {
      toast({
        title: "请填写完整信息",
        description: "AppID 和 AppSecret 不能为空",
        variant: "destructive",
      });
      return;
    }
    setLoading(true);
    try {
      await fetchDingTalkBind(dingtalkForm);
      toast({
        title: editingDingtalkBot ? "钉钉机器人已更新" : "钉钉机器人已绑定",
      });
      await loadChannelData();
      setDingtalkDialogOpen(false);
      setDingtalkForm({ appId: "", appSecret: "", mode: "WEBHOOK", scope: "OWNER", botName: "", aiCardId: "" });
      setEditingDingtalkBot(null);
    } catch (error: any) {
      toast({
        title: editingDingtalkBot ? "更新失败" : "绑定失败",
        description: error.message || (editingDingtalkBot ? "更新失败，请稍后重试" : "绑定失败，请稍后重试"),
        variant: "destructive",
      });
    } finally {
      setLoading(false);
    }
  };

  const handleFeiShuBind = async () => {
    if (!feishuForm.appId || !feishuForm.appSecret) {
      toast({
        title: "请填写完整信息",
        description: "AppID 和 AppSecret 不能为空",
        variant: "destructive",
      });
      return;
    }
    setLoading(true);
    try {
      await fetchFeiShuBind(feishuForm);
      toast({
        title: editingFeishuBot ? "飞书机器人已更新" : "飞书机器人已绑定",
      });
      await loadChannelData();
      setFeishuDialogOpen(false);
      setFeishuForm({ appId: "", appSecret: "", mode: "WEBHOOK", scope: "OWNER", botName: "" });
      setEditingFeishuBot(null);
    } catch (error: any) {
      toast({
        title: editingFeishuBot ? "更新失败" : "绑定失败",
        description: error.message || (editingFeishuBot ? "更新失败，请稍后重试" : "绑定失败，请稍后重试"),
        variant: "destructive",
      });
    } finally {
      setLoading(false);
    }
  };

  const handleDingtalkUserBind = async () => {
    if (!dingtalkOpenIdForm.openId) {
      toast({
        title: "请填写完整信息",
        description: "钉钉 OpenID 不能为空",
        variant: "destructive",
      });
      return;
    }
    setLoading(true);
    try {
      await updateUserDetail({
        dingDingId: dingtalkOpenIdForm.openId
      });
      toast({
        title: "钉钉 OpenID 已绑定",
      });
      setDingtalkUserBindDialogOpen(false);
      setDingtalkOpenIdForm({ openId: "" });
      loadChannelData();
    } catch (error: any) {
      toast({
        title: "绑定失败",
        description: error.message || "绑定失败，请稍后重试",
        variant: "destructive",
      });
    } finally {
      setLoading(false);
    }
  };

  const handleFeishuUserBind = async () => {
    if (!feishuOpenIdForm.openId) {
      toast({
        title: "请填写完整信息",
        description: "飞书 OpenID 不能为空",
        variant: "destructive",
      });
      return;
    }
    setLoading(true);
    try {
      await updateUserDetail({
        feiShuId: feishuOpenIdForm.openId
      });
      toast({
        title: "飞书 OpenID 已绑定",
      });
      setFeishuUserBindDialogOpen(false);
      setFeishuOpenIdForm({ openId: "" });
      loadChannelData();
    } catch (error: any) {
      toast({
        title: "绑定失败",
        description: error.message || "绑定失败，请稍后重试",
        variant: "destructive",
      });
    } finally {
      setLoading(false);
    }
  };

  const handleWechatBind = async () => {
    try {
      const result = await fetchWeChatBindQrCode();
      const qrUrl = result.qrUrl || result.qrCode;
      if (qrUrl) {
        window.open(qrUrl, '', 'width=500,height=600,scrollbars=yes,resizable=yes');
      } else {
        toast({
          title: "获取二维码失败",
          description: "未获取到有效的二维码链接",
          variant: "destructive",
        });
      }
    } catch (error: any) {
      toast({
        title: "获取二维码失败",
        description: error.message,
        variant: "destructive",
      });
    }
  };

  return (
    <div className="max-w-4xl mx-auto">
      <div className="font-bold text-lg mb-6">渠道配置</div>
      {userStatus.error && <QueryFeedback error={userStatus.error} onRetry={loadUser} />}
      <Tabs value={activeTab} onValueChange={setActiveTab}>
        <TabsList className="grid w-full grid-cols-3">
          <TabsTrigger value="dingtalk">钉钉机器人</TabsTrigger>
          <TabsTrigger value="feishu">飞书机器人</TabsTrigger>
          <TabsTrigger value="wechat">微信 ClawBot</TabsTrigger>
        </TabsList>
        <TabsContent value="dingtalk" className="mt-6">
          <Card>
            <CardHeader>
              <CardTitle>钉钉机器人</CardTitle>
            </CardHeader>
            <CardContent>
              <div className="space-y-4">
                <div className="flex flex-wrap justify-between items-center gap-3">
                  <span className="text-sm text-muted-foreground">
                    {!dingStatus.loading && !dingStatus.error && dingStatus.enabled ? `已绑定 ${dingtalkList.length} 个机器人` : ""}
                  </span>
                  <Dialog open={dingtalkDialogOpen} onOpenChange={setDingtalkDialogOpen}>
                    <DialogTrigger asChild>
                      <Button disabled={dingStatus.loading || !dingStatus.enabled || Boolean(dingStatus.error)} onClick={() => {
                        setDingtalkForm({
                          appId: "",
                          appSecret: "",
                          mode: "WEBHOOK",
                          scope: "OWNER",
                          botName: "",
                          aiCardId: "",
                        });
                        setEditingDingtalkBot(null);
                      }}>添加机器人</Button>
                    </DialogTrigger>
                    <DialogContent>
                      <DialogHeader>
                        <DialogTitle>{editingDingtalkBot ? "编辑钉钉机器人" : "添加钉钉机器人"}</DialogTitle>
                      </DialogHeader>
                      <div className="space-y-4 py-4">
                        <div>
                          <label className="text-sm font-medium">AppID</label>
                          <Input
                            value={dingtalkForm.appId}
                            onChange={(e) => setDingtalkForm({ ...dingtalkForm, appId: e.target.value })}
                            placeholder="请输入钉钉 AppID"
                            className="mt-1"
                          />
                        </div>
                        <div>
                          <label className="text-sm font-medium">AppSecret</label>
                          <Input
                            value={dingtalkForm.appSecret}
                            onChange={(e) => setDingtalkForm({ ...dingtalkForm, appSecret: e.target.value })}
                            placeholder="请输入钉钉 AppSecret"
                            className="mt-1"
                            type="password"
                          />
                        </div>
                        <div>
                          <label className="text-sm font-medium">机器人昵称</label>
                          <Input
                            value={dingtalkForm.botName}
                            onChange={(e) => setDingtalkForm({ ...dingtalkForm, botName: e.target.value })}
                            placeholder="请输入机器人昵称"
                            className="mt-1"
                          />
                        </div>
                        <div>
                          <label className="text-sm font-medium">AI卡片模板ID</label>
                          <Input
                            value={dingtalkForm.aiCardId}
                            onChange={(e) => setDingtalkForm({ ...dingtalkForm, aiCardId: e.target.value })}
                            placeholder="用于流式返回的卡片模板ID"
                            className="mt-1"
                          />
                        </div>
                        <div>
                          <label className="text-sm font-medium">Scope（权限范围）</label>
                          <Select
                            value={dingtalkForm.scope}
                            onValueChange={(value) => setDingtalkForm({ ...dingtalkForm, scope: value })}
                          >
                            <SelectTrigger className="mt-1">
                              <SelectValue placeholder="请选择权限范围" />
                            </SelectTrigger>
                            <SelectContent>
                              <SelectItem value="OWNER">机器人的归属者的聊天渠道</SelectItem>
                              <SelectItem value="LOGIN">用户登录的聊天渠道</SelectItem>
                              <SelectItem value="VIP">VIP用户可以享受的聊天渠道</SelectItem>
                              <SelectItem value="PUBLIC">所有人都可以接入的聊天渠道</SelectItem>
                            </SelectContent>
                          </Select>
                        </div>
                        <Button onClick={handleDingtalkBind} disabled={loading} className="w-full">
                          {loading ? "绑定中..." : (editingDingtalkBot ? "更新" : "确认绑定")}
                        </Button>
                      </div>
                    </DialogContent>
                  </Dialog>
                </div>
                {dingStatus.loading || dingStatus.error || !dingStatus.enabled ? <QueryFeedback loading={dingStatus.loading} error={dingStatus.error} onRetry={() => loadBot("ding")} empty="钉钉渠道未启用" /> : dingtalkList.length > 0 ? (
                  <div className="space-y-2">
                    {dingtalkList.map((item, index) => (
                      <button type="button" aria-label={`编辑${item.botName || item.appId || "机器人"}`}
                        key={index} 
                        className="block w-full min-w-0 p-3 border rounded-lg text-left hover:bg-muted/50 transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-600"
                        onClick={() => {
                          setDingtalkForm({
                            appId: item.appId || "",
                            appSecret: item.appSecret || "",
                            mode: item.mode || "WEBHOOK",
                            scope: item.scope || "OWNER",
                            botName: item.botName || "",
                            aiCardId: item.aiCardId || "",
                          });
                          setEditingDingtalkBot(item);
                          setDingtalkDialogOpen(true);
                        }}
                      >
                        <span className="block truncate font-medium" title={item.botName || item.appId}>{item.botName || item.appId}</span>
                        {item.botName && <span className="mt-1 block truncate text-sm text-muted-foreground" title={item.appId}>AppID: {item.appId}</span>}
                        {item.state && <span className="mt-2 block text-xs text-muted-foreground">{item.state === "NORMAL" ? "正常" : "异常"}</span>}
                      </button>
                    ))}
                  </div>
                ) : (
                  <div className="text-center py-8 text-muted-foreground">
                    暂无绑定的钉钉机器人
                  </div>
                )}
                <div className="border-t pt-4 mt-4">
                  <div className="flex flex-wrap justify-between items-center gap-3">
                    <div>
                      <div className="font-medium">绑定钉钉账号</div>
                      {userInfo.dingDingId && (
                          <div className="max-w-full break-all text-sm text-green-600 mt-1">
                            当前绑定: {userInfo.dingDingId}
                          </div>
                        )}
                      </div>
                      <Dialog open={dingtalkUserBindDialogOpen} onOpenChange={setDingtalkUserBindDialogOpen}>
                        <DialogTrigger asChild>
                          <Button variant="outline" disabled={dingStatus.loading || !dingStatus.enabled || userStatus.loading || Boolean(userStatus.error)}>
                            {userInfo.dingDingId ? "修改绑定" : "绑定账号"}
                        </Button>
                      </DialogTrigger>
                      <DialogContent>
                        <DialogHeader>
                          <DialogTitle>绑定钉钉账号</DialogTitle>
                        </DialogHeader>
                        <div className="space-y-4 py-4">
                          <div>
                            <label className="text-sm font-medium">钉钉 OpenID</label>
                            <Input
                              value={dingtalkOpenIdForm.openId}
                              onChange={(e) => setDingtalkOpenIdForm({ openId: e.target.value })}
                              placeholder="请输入您的钉钉 OpenID"
                              className="mt-1"
                            />
                          </div>
                          <Button onClick={handleDingtalkUserBind} disabled={loading} className="w-full">
                            {loading ? "绑定中..." : "确认绑定"}
                          </Button>
                        </div>
                      </DialogContent>
                    </Dialog>
                  </div>
                </div>
              </div>
            </CardContent>
          </Card>
        </TabsContent>
        <TabsContent value="feishu" className="mt-6">
          <Card>
            <CardHeader>
              <CardTitle>飞书机器人</CardTitle>
            </CardHeader>
            <CardContent>
              <div className="space-y-4">
                <div className="flex flex-wrap justify-between items-center gap-3">
                  <span className="text-sm text-muted-foreground">
                    {!feiStatus.loading && !feiStatus.error && feiStatus.enabled ? `已绑定 ${feishuList.length} 个机器人` : ""}
                  </span>
                  <Dialog open={feishuDialogOpen} onOpenChange={setFeishuDialogOpen}>
                    <DialogTrigger asChild>
                      <Button disabled={feiStatus.loading || !feiStatus.enabled || Boolean(feiStatus.error)} onClick={() => {
                        setFeishuForm({
                          appId: "",
                          appSecret: "",
                          mode: "WEBHOOK",
                          scope: "OWNER",
                          botName: "",
                        });
                        setEditingFeishuBot(null);
                      }}>添加机器人</Button>
                    </DialogTrigger>
                    <DialogContent>
                      <DialogHeader>
                        <DialogTitle>{editingFeishuBot ? "编辑飞书机器人" : "添加飞书机器人"}</DialogTitle>
                      </DialogHeader>
                      <div className="space-y-4 py-4">
                        <div>
                          <label className="text-sm font-medium">AppID</label>
                          <Input
                            value={feishuForm.appId}
                            onChange={(e) => setFeishuForm({ ...feishuForm, appId: e.target.value })}
                            placeholder="请输入飞书 AppID"
                            className="mt-1"
                          />
                        </div>
                        <div>
                          <label className="text-sm font-medium">AppSecret</label>
                          <Input
                            value={feishuForm.appSecret}
                            onChange={(e) => setFeishuForm({ ...feishuForm, appSecret: e.target.value })}
                            placeholder="请输入飞书 AppSecret"
                            className="mt-1"
                            type="password"
                          />
                        </div>
                        <div>
                          <label className="text-sm font-medium">机器人昵称</label>
                          <Input
                            value={feishuForm.botName}
                            onChange={(e) => setFeishuForm({ ...feishuForm, botName: e.target.value })}
                            placeholder="请输入机器人昵称"
                            className="mt-1"
                          />
                        </div>
                        <div>
                          <label className="text-sm font-medium">Scope（权限范围）</label>
                          <Select
                            value={feishuForm.scope}
                            onValueChange={(value) => setFeishuForm({ ...feishuForm, scope: value })}
                          >
                            <SelectTrigger className="mt-1">
                              <SelectValue placeholder="请选择权限范围" />
                            </SelectTrigger>
                            <SelectContent>
                              <SelectItem value="OWNER">机器人的归属者的聊天渠道</SelectItem>
                              <SelectItem value="LOGIN">用户登录的聊天渠道</SelectItem>
                              <SelectItem value="VIP">VIP用户可以享受的聊天渠道</SelectItem>
                              <SelectItem value="PUBLIC">所有人都可以接入的聊天渠道</SelectItem>
                            </SelectContent>
                          </Select>
                        </div>
                        <Button onClick={handleFeiShuBind} disabled={loading} className="w-full">
                          {loading ? "绑定中..." : (editingFeishuBot ? "更新" : "确认绑定")}
                        </Button>
                      </div>
                    </DialogContent>
                  </Dialog>
                </div>
                {feiStatus.loading || feiStatus.error || !feiStatus.enabled ? <QueryFeedback loading={feiStatus.loading} error={feiStatus.error} onRetry={() => loadBot("fei")} empty="飞书渠道未启用" /> : feishuList.length > 0 ? (
                  <div className="space-y-2">
                    {feishuList.map((item, index) => (
                      <button type="button" aria-label={`编辑${item.botName || item.appId || "机器人"}`}
                        key={index} 
                        className="block w-full min-w-0 p-3 border rounded-lg text-left hover:bg-muted/50 transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-600"
                        onClick={() => {
                          setFeishuForm({
                            appId: item.appId || "",
                            appSecret: item.appSecret || "",
                            mode: item.mode || "WEBHOOK",
                            scope: item.scope || "OWNER",
                            botName: item.botName || "",
                          });
                          setEditingFeishuBot(item);
                          setFeishuDialogOpen(true);
                        }}
                      >
                        <span className="block truncate font-medium" title={item.botName || item.appId}>{item.botName || item.appId}</span>
                        {item.botName && <span className="mt-1 block truncate text-sm text-muted-foreground" title={item.appId}>AppID: {item.appId}</span>}
                        {item.state && <span className="mt-2 block text-xs text-muted-foreground">{item.state === "NORMAL" ? "正常" : "异常"}</span>}
                      </button>
                    ))}
                  </div>
                ) : (
                  <div className="text-center py-8 text-muted-foreground">
                    暂无绑定的飞书机器人
                  </div>
                )}
                <div className="border-t pt-4 mt-4">
                  <div className="flex flex-wrap justify-between items-center gap-3">
                    <div>
                      <div className="font-medium">绑定飞书账号</div>
                      {userInfo.feiShuId && (
                          <div className="max-w-full break-all text-sm text-green-600 mt-1">
                            当前绑定: {userInfo.feiShuId}
                          </div>
                        )}
                      </div>
                      <Dialog open={feishuUserBindDialogOpen} onOpenChange={setFeishuUserBindDialogOpen}>
                        <DialogTrigger asChild>
                          <Button variant="outline" disabled={feiStatus.loading || !feiStatus.enabled || userStatus.loading || Boolean(userStatus.error)}>
                            {userInfo.feiShuId ? "修改绑定" : "绑定账号"}
                        </Button>
                      </DialogTrigger>
                      <DialogContent>
                        <DialogHeader>
                          <DialogTitle>绑定飞书账号</DialogTitle>
                        </DialogHeader>
                        <div className="space-y-4 py-4">
                          <div>
                            <label className="text-sm font-medium">飞书 OpenID</label>
                            <Input
                              value={feishuOpenIdForm.openId}
                              onChange={(e) => setFeishuOpenIdForm({ openId: e.target.value })}
                              placeholder="请输入您的飞书 OpenID"
                              className="mt-1"
                            />
                          </div>
                          <Button onClick={handleFeishuUserBind} disabled={loading} className="w-full">
                            {loading ? "绑定中..." : "确认绑定"}
                          </Button>
                        </div>
                      </DialogContent>
                    </Dialog>
                  </div>
                </div>
              </div>
            </CardContent>
          </Card>
        </TabsContent>
        <TabsContent value="wechat" className="mt-6">
          <Card>
            <CardHeader>
              <CardTitle>微信 ClawBot</CardTitle>
            </CardHeader>
            <CardContent>
              <div className="space-y-4">
                <div className="flex flex-wrap justify-between items-center gap-3">
                  <span className="text-sm text-muted-foreground">
                    {!wechatLoading && !wechatError && wechatEnabled ? `已绑定 ${wechatList.length} 个机器人` : ""}
                  </span>
                  <Button disabled={wechatLoading || !wechatEnabled || Boolean(wechatError)} onClick={handleWechatBind} variant={wechatList.length > 0 ? "secondary" : "default"}>
                    {wechatList.length > 0 ? "重新绑定" : "扫码绑定"}<ExternalLink className="ml-2 h-4 w-4" />
                  </Button>
                </div>
                {wechatLoading ? <div role="status" className="py-8 text-center text-muted-foreground">加载中…</div>
                : wechatError ? <div role="alert" className="py-8 text-center text-red-600"><p>{wechatError}</p><Button variant="outline" className="mt-3" onClick={loadWechatData}>重试</Button></div>
                : !wechatEnabled ? <div role="status" className="py-8 text-center text-muted-foreground">微信渠道未启用</div>
                : wechatList.length > 0 ? (
                  <div className="space-y-2">
                    {wechatList.map((item, index) => (
                      <div key={index} className="flex min-w-0 items-center justify-between p-3 border rounded-lg [overflow-wrap:anywhere]">
                        <div>
                          <div className="font-medium">微信 ClawBot</div>
                          <div className="text-sm text-muted-foreground">
                            UserID: {item.userId} <br/> AppID: {item.appId}
                          </div>
                        </div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="text-center py-8 text-muted-foreground">
                    暂无绑定账号
                  </div>
                )}
              </div>
            </CardContent>
          </Card>
        </TabsContent>
      </Tabs>
    </div>
  );
}
