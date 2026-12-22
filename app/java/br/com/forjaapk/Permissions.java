package br.com.forjaapk;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Catálogo de permissões da etapa 7 — só as marcadas entram no APK gerado. */
final class Permissions {

    static final class Item {
        final String key;
        final String label;
        final String description;
        final String[] manifestNames;
        final String[] runtimeNames; // permissões perigosas pedidas em execução

        Item(String key, String label, String description,
             String[] manifestNames, String[] runtimeNames) {
            this.key = key;
            this.label = label;
            this.description = description;
            this.manifestNames = manifestNames;
            this.runtimeNames = runtimeNames;
        }
    }

    private Permissions() {}

    static List<Item> all() {
        List<Item> list = new ArrayList<>();
        list.add(new Item("internet", "Internet",
                "Carregar conteúdo on-line, APIs e CDNs",
                new String[]{"android.permission.INTERNET",
                        "android.permission.ACCESS_NETWORK_STATE"},
                new String[]{}));
        list.add(new Item("camera", "Câmera",
                "Vídeo com getUserMedia, selfies e leitura de QR/código de barras",
                new String[]{"android.permission.CAMERA"},
                new String[]{"android.permission.CAMERA"}));
        list.add(new Item("microphone", "Microfone",
                "Gravação de áudio e entrada de voz",
                new String[]{"android.permission.RECORD_AUDIO",
                        "android.permission.MODIFY_AUDIO_SETTINGS"},
                new String[]{"android.permission.RECORD_AUDIO"}));
        list.add(new Item("location", "Localização",
                "navigator.geolocation (GPS)",
                new String[]{"android.permission.ACCESS_FINE_LOCATION"},
                new String[]{"android.permission.ACCESS_FINE_LOCATION"}));
        list.add(new Item("approxLocation", "Apenas localização aproximada",
                "Localização no nível da cidade sem precisão de GPS (escolha esta ou Localização)",
                new String[]{"android.permission.ACCESS_COARSE_LOCATION"},
                new String[]{"android.permission.ACCESS_COARSE_LOCATION"}));
        list.add(new Item("vibration", "Vibração",
                "navigator.vibrate e Forja.vibrate(ms)",
                new String[]{"android.permission.VIBRATE"},
                new String[]{}));
        list.add(new Item("notifications", "Notificações e lembretes",
                "Forja.notify(título, texto) e lembretes agendados",
                new String[]{"android.permission.POST_NOTIFICATIONS",
                        "android.permission.RECEIVE_BOOT_COMPLETED"},
                new String[]{"android.permission.POST_NOTIFICATIONS"}));
        list.add(new Item("exactAlarm", "Lembretes no horário exato",
                "Precisão de despertador para notificações agendadas (o usuário precisa permitir no Android 12+)",
                new String[]{"android.permission.SCHEDULE_EXACT_ALARM"},
                new String[]{}));
        list.add(new Item("wakeLock", "Manter ativo",
                "Impede que o dispositivo entre em suspensão durante a reprodução",
                new String[]{"android.permission.WAKE_LOCK"},
                new String[]{}));
        list.add(new Item("activity", "Atividade física",
                "Sensor de passos (Forja.getSteps())",
                new String[]{"android.permission.ACTIVITY_RECOGNITION"},
                new String[]{"android.permission.ACTIVITY_RECOGNITION"}));
        list.add(new Item("biometric", "Digital / desbloqueio facial",
                "Autenticação com Forja.biometric() — ouça o evento forja-biometric",
                new String[]{"android.permission.USE_BIOMETRIC"},
                new String[]{}));
        list.add(new Item("nfc", "Tags NFC",
                "Ler tags NFC — ouça o evento forja-nfc com o texto da tag",
                new String[]{"android.permission.NFC"},
                new String[]{}));
        list.add(new Item("audioFiles", "Músicas e arquivos de áudio",
                "Ler arquivos de áudio em seletores de arquivos no Android 13+",
                new String[]{"android.permission.READ_MEDIA_AUDIO"},
                new String[]{"android.permission.READ_MEDIA_AUDIO"}));
        list.add(new Item("phoneState", "Estado do telefone",
                "Ler estado de chamada / tipo de rede (raramente necessário; o Play revisa)",
                new String[]{"android.permission.READ_PHONE_STATE"},
                new String[]{"android.permission.READ_PHONE_STATE"}));
        list.add(new Item("legacyStorage", "Armazenamento legado",
                "Salvar downloads no Android 9 e anteriores",
                new String[]{"android.permission.READ_EXTERNAL_STORAGE"},
                new String[]{}));
        list.add(new Item("allMedia", "Todas as fotos e vídeos",
                "Ler todas as fotos e vídeos do aparelho. Upload e salvar imagens funcionam sem isso",
                new String[]{"android.permission.READ_MEDIA_IMAGES",
                        "android.permission.READ_MEDIA_VIDEO"},
                new String[]{"android.permission.READ_MEDIA_IMAGES",
                        "android.permission.READ_MEDIA_VIDEO"}));
        return list;
    }

    static Set<String> selectedKeys(Project project) {
        Set<String> keys = new LinkedHashSet<>();
        if (project.permissions != null) {
            for (String key : project.permissions.split(",")) {
                if (!key.trim().isEmpty()) keys.add(key.trim());
            }
        }
        // Recursos ligados puxam a permissão correspondente.
        if (project.notifyEnabled || project.reminderEnabled) keys.add("notifications");
        if (project.adEnabled || project.purchaseEnabled) keys.add("internet");
        return keys;
    }

    static void setSelected(Project project, String key, boolean selected) {
        Set<String> keys = new LinkedHashSet<>();
        if (project.permissions != null) {
            for (String existing : project.permissions.split(",")) {
                if (!existing.trim().isEmpty()) keys.add(existing.trim());
            }
        }
        if (selected) keys.add(key);
        else keys.remove(key);
        project.permissions = String.join(",", keys);
    }

    /** Nomes android.permission.* que ficam no manifesto do APK gerado. */
    static Set<String> manifestNames(Project project) {
        Set<String> selected = selectedKeys(project);
        Set<String> names = new LinkedHashSet<>();
        for (Item item : all()) {
            if (selected.contains(item.key)) {
                for (String name : item.manifestNames) names.add(name);
            }
        }
        return names;
    }

    static List<String> runtimeNames(Project project) {
        Set<String> selected = selectedKeys(project);
        List<String> names = new ArrayList<>();
        for (Item item : all()) {
            if (selected.contains(item.key)) {
                for (String name : item.runtimeNames) {
                    if (!names.contains(name)) names.add(name);
                }
            }
        }
        return names;
    }

    static String summary(Project project) {
        Set<String> selected = selectedKeys(project);
        List<String> labels = new ArrayList<>();
        for (Item item : all()) {
            if (selected.contains(item.key)) labels.add(item.label);
        }
        return labels.isEmpty() ? "Nenhuma" : String.join(", ", labels);
    }
}
